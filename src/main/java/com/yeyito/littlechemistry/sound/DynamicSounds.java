package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Plays AI-authored content sounds from generated behavior. A {@code sound} is this content's own sound id
 * ({@code "hum"}), another content's ({@code "steam_engine/hum"}), or for one-shots also a registered sound such as
 * {@code "minecraft:block.anvil.land"}. On the server every call reaches the players in range through Minecraft's own
 * sound packets (loops through a small tracked channel); on a client (a live feature's client half) it plays only
 * for that player. Volume 0-4 (above 1 only widens the range), pitch 0.5-2 (1 is as authored).
 */
public final class DynamicSounds {
	private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
	private static volatile @Nullable ClientBridge clientBridge;

	private DynamicSounds() {
	}

	/** Plays a one-shot at a position. */
	public static boolean play(Level level, double x, double y, double z, DynamicContentDefinition definition,
			String sound, float volume, float pitch) {
		volume = clampVolume(volume);
		pitch = clampPitch(pitch);
		DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.reference(definition, sound);
		SoundEvent event;
		SoundSource source;
		if (resolved != null) {
			event = resolved.event();
			source = resolved.source();
		} else {
			event = DynamicSoundEvents.registered(sound);
			source = SoundSource.BLOCKS;
			if (event == null) return missing(definition, sound);
		}
		if (level.isClientSide()) {
			level.playLocalSound(x, y, z, event, source, volume, pitch, false);
		} else {
			level.playSound(null, x, y, z, holder(event), source, volume, pitch);
		}
		return true;
	}

	/** Plays a one-shot at the center of a block. */
	public static boolean play(Level level, BlockPos pos, DynamicContentDefinition definition, String sound,
			float volume, float pitch) {
		return play(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, definition, sound, volume, pitch);
	}

	/** Plays a one-shot that follows an entity while it lasts. */
	public static boolean play(Entity entity, DynamicContentDefinition definition, String sound, float volume,
			float pitch) {
		volume = clampVolume(volume);
		pitch = clampPitch(pitch);
		DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.reference(definition, sound);
		SoundEvent event;
		SoundSource source;
		if (resolved != null) {
			event = resolved.event();
			source = resolved.source();
		} else {
			event = DynamicSoundEvents.registered(sound);
			source = entity.getSoundSource();
			if (event == null) return missing(definition, sound);
		}
		Level level = entity.level();
		if (level.isClientSide()) {
			level.playLocalSound(entity, event, source, volume, pitch);
		} else {
			level.playSound(null, entity, holder(event), source, volume, pitch);
		}
		return true;
	}

	/**
	 * Starts or keeps a looping content sound attached to an entity (a machine's hum, an engine, a held tool's whir).
	 * Call it every tick or at least once a second while it should play, with the current volume and pitch; it fades
	 * out by itself about 1.5 s after the last call or at once with {@link #stopLoop(Entity, DynamicContentDefinition,
	 * String)}. The sound must be a {@code "loop": true} content sound.
	 */
	public static boolean loop(Entity entity, DynamicContentDefinition definition, String sound, float volume,
			float pitch) {
		DynamicSoundEvents.Resolved resolved = loopable(definition, sound);
		if (resolved == null) return false;
		if (entity.level() instanceof ServerLevel serverLevel) {
			DynamicSoundLoops.loop(serverLevel, entity, null, resolved, clampVolume(volume), clampPitch(pitch));
		} else if (clientBridge != null) {
			clientBridge.loop(entity, null, resolved, clampVolume(volume), clampPitch(pitch));
		}
		return true;
	}

	/** {@link #loop(Entity, DynamicContentDefinition, String, float, float)} anchored at a block's center. */
	public static boolean loop(Level level, BlockPos pos, DynamicContentDefinition definition, String sound,
			float volume, float pitch) {
		DynamicSoundEvents.Resolved resolved = loopable(definition, sound);
		if (resolved == null) return false;
		if (level instanceof ServerLevel serverLevel) {
			DynamicSoundLoops.loop(serverLevel, null, pos, resolved, clampVolume(volume), clampPitch(pitch));
		} else if (clientBridge != null) {
			clientBridge.loop(null, pos, resolved, clampVolume(volume), clampPitch(pitch));
		}
		return true;
	}

	public static void stopLoop(Entity entity, DynamicContentDefinition definition, String sound) {
		DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.reference(definition, sound);
		if (resolved == null) return;
		if (entity.level() instanceof ServerLevel serverLevel) {
			DynamicSoundLoops.stopLoop(serverLevel, entity, null, resolved.definition().name(), resolved.sound().id());
		} else if (clientBridge != null) {
			clientBridge.stop(entity, null, resolved);
		}
	}

	public static void stopLoop(Level level, BlockPos pos, DynamicContentDefinition definition, String sound) {
		DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.reference(definition, sound);
		if (resolved == null) return;
		if (level instanceof ServerLevel serverLevel) {
			DynamicSoundLoops.stopLoop(serverLevel, null, pos, resolved.definition().name(), resolved.sound().id());
		} else if (clientBridge != null) {
			clientBridge.stop(null, pos, resolved);
		}
	}

	/** Whether {@code sound} names an existing content sound for this definition. */
	public static boolean exists(DynamicContentDefinition definition, String sound) {
		return DynamicSoundEvents.reference(definition, sound) != null;
	}

	/** The playable event of a content sound, e.g. for vanilla APIs that take a {@code SoundEvent}; null if missing. */
	public static @Nullable SoundEvent event(DynamicContentDefinition definition, String sound) {
		DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.reference(definition, sound);
		return resolved == null ? null : resolved.event();
	}

	private static DynamicSoundEvents.@Nullable Resolved loopable(DynamicContentDefinition definition, String sound) {
		DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.reference(definition, sound);
		if (resolved == null) {
			missing(definition, sound);
			return null;
		}
		if (!resolved.sound().recipe().loop()) {
			String key = "loop:" + resolved.definition().name() + "/" + resolved.sound().id();
			if (WARNED.add(key)) {
				LittleChemistry.LOGGER.warn("Generated behavior looped {}/{}, which is not a \"loop\": true sound",
						resolved.definition().name(), resolved.sound().id());
			}
			return null;
		}
		return resolved;
	}

	private static Holder<SoundEvent> holder(SoundEvent event) {
		return BuiltInRegistries.SOUND_EVENT.wrapAsHolder(event);
	}

	private static boolean missing(@Nullable DynamicContentDefinition definition, String sound) {
		String key = (definition == null ? "<none>" : definition.name()) + ":" + sound;
		if (WARNED.add(key)) LittleChemistry.LOGGER.warn("Generated behavior played unknown sound {}", key);
		return false;
	}

	private static float clampVolume(float volume) {
		return Float.isFinite(volume) ? Math.max(0F, Math.min(4F, volume)) : 1F;
	}

	private static float clampPitch(float pitch) {
		return Float.isFinite(pitch) ? Math.max(0.5F, Math.min(2F, pitch)) : 1F;
	}

	/** Installed by the client so client-side behavior can run loops locally. */
	public interface ClientBridge {
		void loop(@Nullable Entity entity, @Nullable BlockPos pos, DynamicSoundEvents.Resolved sound, float volume,
				float pitch);

		void stop(@Nullable Entity entity, @Nullable BlockPos pos, DynamicSoundEvents.Resolved sound);
	}

	public static void installClientBridge(ClientBridge bridge) {
		clientBridge = bridge;
	}
}
