package com.yeyito.littlechemistry.client.sound;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A sustained content sound: an OpenAL-looped buffer that follows its entity (or stays at a position), glides to new
 * volume/pitch targets, fades in, and fades out over about 8 ticks when stopped or when its entity is gone.
 */
final class DynamicLoopSound extends AbstractTickableSoundInstance {
	private final @Nullable Entity entity;
	private float targetVolume;
	private float targetPitch;
	private boolean stopping;

	DynamicLoopSound(SoundEvent event, SoundSource source, @Nullable Entity entity, Vec3 position, float volume,
			float pitch, boolean looping) {
		super(event, source, SoundInstance.createUnseededRandom());
		this.entity = entity;
		this.looping = looping;
		this.delay = 0;
		this.targetVolume = volume;
		this.targetPitch = pitch;
		this.volume = looping ? Math.min(volume, 0.05F) : volume;
		this.pitch = pitch;
		Vec3 at = entity == null ? position : entity.position();
		this.x = at.x;
		this.y = at.y;
		this.z = at.z;
	}

	void retarget(float volume, float pitch) {
		if (stopping) return;
		targetVolume = volume;
		targetPitch = pitch;
	}

	void fadeOut() {
		stopping = true;
	}

	boolean stopping() {
		return stopping || isStopped();
	}

	@Override
	public boolean canStartSilent() {
		return true;
	}

	@Override
	public void tick() {
		if (entity != null) {
			if (entity.isRemoved()) {
				stopping = true;
			} else {
				x = entity.getX();
				y = entity.getY() + entity.getBbHeight() * 0.5;
				z = entity.getZ();
			}
		}
		if (stopping) {
			volume -= Math.max(0.02F, targetVolume * 0.125F);
			if (volume <= 0.0F || !looping) stop();
			return;
		}
		volume += (targetVolume - volume) * 0.3F;
		pitch += (targetPitch - pitch) * 0.3F;
	}
}
