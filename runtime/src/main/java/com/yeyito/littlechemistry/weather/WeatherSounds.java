package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.sound.DynamicSoundEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

/** A weather sound reference: this content's sound id, {@code other_content/id}, or a vanilla sound id. */
public final class WeatherSounds {
	private WeatherSounds() {
	}

	/** @param loop whether it is a {@code "loop": true} content sound (vanilla sounds count as not looping) */
	public record Resolved(SoundEvent event, SoundSource source, boolean loop, boolean vanilla) {
	}

	public static @Nullable Resolved resolve(DynamicContentDefinition owner, @Nullable String reference) {
		if (reference == null) return null;
		DynamicSoundEvents.Resolved content = DynamicSoundEvents.reference(owner, reference);
		if (content != null) return new Resolved(content.event(), SoundSource.WEATHER, content.sound().recipe().loop(), false);
		if (reference.indexOf(':') < 0 && reference.indexOf('.') < 0) return null;
		Identifier id = Identifier.tryParse(reference.contains(":") ? reference : "minecraft:" + reference);
		SoundEvent event = id == null ? null : BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(null);
		return event == null ? null : new Resolved(event, SoundSource.WEATHER, false, true);
	}
}
