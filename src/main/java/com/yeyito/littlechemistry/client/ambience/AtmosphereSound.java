package com.yeyito.littlechemistry.client.ambience;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * An atmosphere sound: a bed emitter (looping, volume and position driven every tick by the client mixer) or a stinger
 * (one-shot). It never attenuates with distance: the mixer sets loudness itself, and the position only pans it. With
 * {@code head} it sits inside the listener's head.
 */
final class AtmosphereSound extends AbstractTickableSoundInstance {
	private float targetVolume;
	private boolean released;

	AtmosphereSound(SoundEvent event, SoundSource source, boolean looping, boolean head, double x, double y, double z,
			float volume, float pitch) {
		super(event, source, SoundInstance.createUnseededRandom());
		this.looping = looping;
		this.delay = 0;
		this.attenuation = SoundInstance.Attenuation.NONE;
		this.relative = head;
		this.x = head ? 0 : x;
		this.y = head ? 0 : y;
		this.z = head ? 0 : z;
		this.volume = volume;
		this.targetVolume = volume;
		this.pitch = pitch;
	}

	void set(double x, double y, double z, float volume) {
		if (!relative) {
			this.x = x;
			this.y = y;
			this.z = z;
		}
		targetVolume = volume;
	}

	void release() {
		released = true;
	}

	@Override
	public boolean canStartSilent() {
		return true;
	}

	@Override
	public void tick() {
		if (released) {
			volume -= 0.05F;
			if (volume <= 0) stop();
			return;
		}
		volume += (targetVolume - volume) * 0.5F;
	}
}
