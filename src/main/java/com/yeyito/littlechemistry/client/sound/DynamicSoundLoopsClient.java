package com.yeyito.littlechemistry.client.sound;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicVehicleEntity;
import com.yeyito.littlechemistry.content.DynamicVehicleSpec;
import com.yeyito.littlechemistry.sound.DynamicSound;
import com.yeyito.littlechemistry.sound.DynamicSoundEvents;
import com.yeyito.littlechemistry.sound.DynamicSoundLoopPayload;
import com.yeyito.littlechemistry.sound.DynamicSoundRole;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Every sustained content sound this client plays: the server's tracked loops and songs, behavior loops started by
 * client-side code, and role loops the client derives itself from what is loaded around the camera (block.loop,
 * entity.loop, vehicle.engine, item.held). Role loops are re-scanned every 10 ticks; vehicle engines retune every tick.
 */
final class DynamicSoundLoopsClient {
	private static final int MAX_ROLE_LOOPS = 24;
	private static final Map<Object, Active> ACTIVE = new HashMap<>();
	private static final Set<DynamicBlockEntity> BLOCKS = Collections.newSetFromMap(new WeakHashMap<>());
	private static int ticks;

	private DynamicSoundLoopsClient() {
	}

	private record Active(DynamicLoopSound sound, String hash, @Nullable Entity entity, boolean role) {
	}

	static void blockLoaded(DynamicBlockEntity entity) {
		BLOCKS.add(entity);
	}

	static void blockUnloaded(DynamicBlockEntity entity) {
		BLOCKS.remove(entity);
	}

	static void receive(DynamicSoundLoopPayload payload) {
		Integer key = payload.loop();
		Active active = ACTIVE.get(key);
		switch (payload.op()) {
			case DynamicSoundLoopPayload.STOP -> {
				if (active != null) {
					active.sound().fadeOut();
					ACTIVE.remove(key);
				}
			}
			case DynamicSoundLoopPayload.UPDATE -> {
				if (active != null) active.sound().retarget(payload.volume(), payload.pitch());
			}
			default -> {
				DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.resolve(payload.sound());
				Minecraft client = Minecraft.getInstance();
				if (resolved == null || client.level == null) return;
				Entity entity = payload.entity() >= 0 ? client.level.getEntity(payload.entity()) : null;
				if (payload.entity() >= 0 && entity == null) return;
				if (active != null) active.sound().fadeOut();
				SoundSource[] sources = SoundSource.values();
				SoundSource source = payload.source() >= 0 && payload.source() < sources.length
						? sources[payload.source()] : resolved.source();
				start(key, resolved, source, entity, new Vec3(payload.x(), payload.y(), payload.z()), payload.volume(),
						payload.pitch(), payload.looping(), false);
				if (!payload.looping() && resolved.sound().has(DynamicSoundRole.JUKEBOX)) {
					client.gui.hud.setNowPlaying(Component.literal(resolved.definition().displayName()));
				}
			}
		}
	}

	/** Client-side behavior loops ({@code DynamicSounds.loop} on a client level): refreshed or they stop. */
	static void bridgeLoop(@Nullable Entity entity, @Nullable BlockPos pos, DynamicSoundEvents.Resolved resolved,
			float volume, float pitch) {
		Object key = bridgeKey(entity, pos, resolved);
		Active active = ACTIVE.get(key);
		BRIDGE_REFRESH.put(key, ticks);
		if (active != null && !active.sound().stopping() && active.hash().equals(resolved.sound().hash())) {
			active.sound().retarget(volume, pitch);
			return;
		}
		Vec3 position = pos == null ? Vec3.ZERO : Vec3.atCenterOf(pos);
		start(key, resolved, resolved.source(), entity, position, volume, pitch, true, false);
	}

	static void bridgeStop(@Nullable Entity entity, @Nullable BlockPos pos, DynamicSoundEvents.Resolved resolved) {
		Object key = bridgeKey(entity, pos, resolved);
		Active active = ACTIVE.remove(key);
		BRIDGE_REFRESH.remove(key);
		if (active != null) active.sound().fadeOut();
	}

	private static final Map<Object, Integer> BRIDGE_REFRESH = new HashMap<>();

	private static Object bridgeKey(@Nullable Entity entity, @Nullable BlockPos pos, DynamicSoundEvents.Resolved resolved) {
		return "bridge:" + (entity != null ? "e" + entity.getId() : pos == null ? "-" : "b" + pos.asLong()) + ":"
				+ resolved.definition().name() + "/" + resolved.sound().id();
	}

	private static void start(Object key, DynamicSoundEvents.Resolved resolved, SoundSource source,
			@Nullable Entity entity, Vec3 position, float volume, float pitch, boolean looping, boolean role) {
		DynamicLoopSound sound = new DynamicLoopSound(resolved.event(), source, entity, position, volume, pitch, looping);
		ACTIVE.put(key, new Active(sound, resolved.sound().hash(), entity, role));
		Minecraft.getInstance().getSoundManager().play(sound);
	}

	static void tick(Minecraft client) {
		ticks++;
		if (client.level == null || client.player == null) {
			if (!ACTIVE.isEmpty()) clear();
			return;
		}
		ACTIVE.values().removeIf(active -> active.sound().isStopped());
		Iterator<Map.Entry<Object, Integer>> bridge = BRIDGE_REFRESH.entrySet().iterator();
		while (bridge.hasNext()) {
			Map.Entry<Object, Integer> entry = bridge.next();
			if (ticks - entry.getValue() <= 30) continue;
			bridge.remove();
			Active active = ACTIVE.remove(entry.getKey());
			if (active != null) active.sound().fadeOut();
		}
		retuneVehicles();
		if (ticks % 10 == 0) scanRoles(client);
	}

	private static void retuneVehicles() {
		for (Active active : ACTIVE.values()) {
			if (!active.role() || !(active.entity() instanceof DynamicVehicleEntity vehicle)) continue;
			float[] tune = engineTune(vehicle);
			active.sound().retarget(tune[0], tune[1]);
		}
	}

	private static float[] engineTune(DynamicVehicleEntity vehicle) {
		DynamicVehicleSpec spec = vehicle.spec();
		double top = spec == null ? 10 : spec.topSpeed();
		Vec3 motion = vehicle.getDeltaMovement();
		double speed = motion.length() * 20.0;
		float pace = (float) Math.min(1.0, speed / Math.max(0.5, top));
		return new float[] {0.45F + 0.55F * pace, 0.8F + 0.6F * pace};
	}

	/** Starts and stops role loops so exactly the qualifying sources near the camera play. */
	private static void scanRoles(Minecraft client) {
		Vec3 camera = client.gameRenderer.mainCamera().position();
		Map<Object, Desired> desired = new HashMap<>();
		for (DynamicBlockEntity block : BLOCKS) {
			if (block.isRemoved() || block.getLevel() != client.level || block.contentId() == null) continue;
			if (!BlockPos.ZERO.equals(block.assemblyOffset())) continue;
			DynamicContentDefinition definition = DynamicContentCatalog.find(block.contentId());
			DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.role(definition, DynamicSoundRole.BLOCK_LOOP);
			if (resolved == null) continue;
			Vec3 at = Vec3.atCenterOf(block.getBlockPos());
			if (!inRange(camera, at, resolved.sound())) continue;
			if (!blockCondition(block, resolved.sound().when())) continue;
			desired.put("block:" + block.getBlockPos().asLong(), new Desired(resolved, null, at, 1F, 1F));
		}
		for (Entity entity : client.level.entitiesForRendering()) {
			if (entity instanceof DynamicCarrierEntity carrier) {
				DynamicContentDefinition definition = carrier.definition();
				if (definition == null || definition.sounds().isEmpty()) continue;
				if (entity instanceof DynamicVehicleEntity vehicle) {
					DynamicSoundEvents.Resolved engine = DynamicSoundEvents.role(definition, DynamicSoundRole.VEHICLE_ENGINE);
					if (engine != null && inRange(camera, entity.position(), engine.sound())
							&& (engine.sound().when() == null ? vehicle.getControllingPassenger() != null
							: rigState(carrier, engine.sound().when()))) {
						float[] tune = engineTune(vehicle);
						desired.put("engine:" + entity.getId(), new Desired(engine, entity, entity.position(), tune[0],
								tune[1]));
					}
					continue;
				}
				DynamicSoundEvents.Resolved loop = DynamicSoundEvents.role(definition, DynamicSoundRole.ENTITY_LOOP);
				if (loop != null && carrier.isAlive() && inRange(camera, entity.position(), loop.sound())
						&& (loop.sound().when() == null || rigState(carrier, loop.sound().when()))) {
					desired.put("entity:" + entity.getId(), new Desired(loop, entity, entity.position(), 1F, 1F));
				}
			}
		}
		for (Player player : client.level.players()) {
			for (InteractionHand hand : InteractionHand.values()) {
				ItemStack stack = player.getItemInHand(hand);
				if (stack.isEmpty()) continue;
				DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
				DynamicSoundEvents.Resolved held = DynamicSoundEvents.role(definition, DynamicSoundRole.ITEM_HELD);
				if (held == null || !inRange(camera, player.position(), held.sound())) continue;
				if ("using".equals(held.sound().when()) && !(player.isUsingItem() && player.getUsedItemHand() == hand)) {
					continue;
				}
				desired.put("held:" + player.getId() + ":" + hand.ordinal(), new Desired(held, player,
						player.position(), 1F, 1F));
			}
		}
		if (desired.size() > MAX_ROLE_LOOPS) {
			// A field of identical machines: only the nearest ones play, so the channel budget stays for everything else.
			List<Map.Entry<Object, Desired>> nearest = new ArrayList<>(desired.entrySet());
			nearest.sort(Comparator.comparingDouble(entry -> entry.getValue().position().distanceToSqr(camera)));
			for (int i = MAX_ROLE_LOOPS; i < nearest.size(); i++) desired.remove(nearest.get(i).getKey());
		}
		Iterator<Map.Entry<Object, Active>> iterator = ACTIVE.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<Object, Active> entry = iterator.next();
			if (!entry.getValue().role()) continue;
			Desired want = desired.remove(entry.getKey());
			if (want == null || !want.resolved().sound().hash().equals(entry.getValue().hash())) {
				entry.getValue().sound().fadeOut();
				iterator.remove();
				if (want != null) desired.put(entry.getKey(), want);
			}
		}
		for (Map.Entry<Object, Desired> entry : desired.entrySet()) {
			Desired want = entry.getValue();
			start(entry.getKey(), want.resolved(), want.resolved().source(), want.entity(), want.position(),
					want.volume(), want.pitch(), true, true);
		}
	}

	private record Desired(DynamicSoundEvents.Resolved resolved, @Nullable Entity entity, Vec3 position, float volume,
			float pitch) {
	}

	private static boolean inRange(Vec3 camera, Vec3 at, DynamicSound sound) {
		double range = sound.range() + 4;
		return camera.distanceToSqr(at) <= range * range;
	}

	/** {@code key} is truthy (present, not empty/0/false) or {@code key=value} matches exactly. */
	static boolean blockCondition(DynamicBlockEntity block, @Nullable String when) {
		if (when == null) return true;
		int equals = when.indexOf('=');
		String key = equals < 0 ? when : when.substring(0, equals);
		String value;
		try {
			value = block.generatedState(key);
		} catch (IllegalArgumentException invalid) {
			return false;
		}
		if (equals >= 0) return when.substring(equals + 1).equals(value);
		return truthy(value);
	}

	static boolean truthy(@Nullable String value) {
		if (value == null || value.isEmpty() || value.equalsIgnoreCase("false")) return false;
		try {
			return Double.parseDouble(value) != 0;
		} catch (NumberFormatException text) {
			return true;
		}
	}

	private static boolean rigState(DynamicCarrierEntity entity, String when) {
		DynamicContentDefinition definition = entity.definition();
		if (definition == null || definition.entityModel() == null || !definition.entityModel().usesRig()) return false;
		var states = definition.entityModel().rig().states();
		int index = states.indexOf(when.contains("=") ? when.substring(0, when.indexOf('=')) : when);
		if (index < 0) return false;
		double[] values = new double[states.size()];
		entity.copyRigStates(values, 0);
		if (when.contains("=")) {
			try {
				return values[index] == Double.parseDouble(when.substring(when.indexOf('=') + 1));
			} catch (NumberFormatException invalid) {
				return false;
			}
		}
		return values[index] != 0;
	}

	static void clear() {
		for (Active active : ACTIVE.values()) active.sound().fadeOut();
		ACTIVE.clear();
		BRIDGE_REFRESH.clear();
		BLOCKS.clear();
	}

	static int size() {
		return ACTIVE.size();
	}
}
