package com.yeyito.littlechemistry.client.weather;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** A weather ambience heard everywhere it reaches: no position, glides to its target volume, fades out when stopped. */
final class WeatherLoopSound extends AbstractTickableSoundInstance {
	private float target;
	private boolean stopping;

	WeatherLoopSound(SoundEvent event, SoundSource source, float volume) {
		super(event, source, SoundInstance.createUnseededRandom());
		this.looping = true;
		this.delay = 0;
		this.relative = true;
		this.attenuation = SoundInstance.Attenuation.NONE;
		this.target = volume;
		this.volume = Math.min(volume, 0.02F);
	}

	void target(float volume) {
		if (!stopping) target = volume;
	}

	void fadeOut() {
		stopping = true;
	}

	@Override
	public boolean canStartSilent() {
		return true;
	}

	@Override
	public void tick() {
		if (stopping) {
			volume -= Math.max(0.01F, volume * 0.08F);
			if (volume <= 0.001F) stop();
			return;
		}
		volume += (target - volume) * 0.08F;
	}
}
