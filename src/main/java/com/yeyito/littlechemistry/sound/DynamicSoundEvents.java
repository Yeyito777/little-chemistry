package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

/**
 * Maps content sounds to unregistered (direct) sound events {@code little_chemistry:dyn/<content>/<sound>}. Vanilla
 * sends direct sound holders by identifier, so the server plays them through Minecraft's own sound packets; each
 * client resolves the identifier against its synchronized catalog (see the client's sound manager hook).
 */
public final class DynamicSoundEvents {
	public static final String PREFIX = "dyn/";

	private DynamicSoundEvents() {
	}

	public record Resolved(DynamicContentDefinition definition, DynamicSound sound) {
		public Identifier id() {
			return DynamicSoundEvents.id(definition.name(), sound.id());
		}

		public SoundEvent event() {
			return SoundEvent.createFixedRangeEvent(id(), sound.range());
		}

		public Holder<SoundEvent> holder() {
			return Holder.direct(event());
		}

		public SoundSource source() {
			return DynamicSoundEvents.source(sound);
		}
	}

	public static Identifier id(String content, String sound) {
		return LittleChemistry.id(PREFIX + content + "/" + sound);
	}

	public static boolean isDynamic(@Nullable Identifier id) {
		return id != null && LittleChemistry.MOD_ID.equals(id.getNamespace()) && id.getPath().startsWith(PREFIX);
	}

	/** The content sound an event identifier names, or null when it is not one or no longer exists. */
	public static @Nullable Resolved resolve(@Nullable Identifier id) {
		if (!isDynamic(id)) return null;
		String rest = id.getPath().substring(PREFIX.length());
		int slash = rest.indexOf('/');
		if (slash <= 0) return null;
		DynamicContentDefinition definition = DynamicContentCatalog.find(rest.substring(0, slash));
		if (definition == null) return null;
		DynamicSound sound = definition.sound(rest.substring(slash + 1));
		return sound == null ? null : new Resolved(definition, sound);
	}

	/**
	 * Resolves a behavior's reference: {@code "hum"} (this content's own sound), {@code "other_content/hum"} (another
	 * content's), or null when neither exists.
	 */
	public static @Nullable Resolved reference(@Nullable DynamicContentDefinition owner, String reference) {
		if (reference == null) return null;
		int slash = reference.indexOf('/');
		if (slash < 0) {
			if (owner == null) return null;
			DynamicContentDefinition current = DynamicContentCatalog.find(owner.name());
			DynamicContentDefinition definition = current != null ? current : owner;
			DynamicSound sound = definition.sound(reference);
			return sound == null ? null : new Resolved(definition, sound);
		}
		DynamicContentDefinition definition = DynamicContentCatalog.find(reference.substring(0, slash));
		if (definition == null) return null;
		DynamicSound sound = definition.sound(reference.substring(slash + 1));
		return sound == null ? null : new Resolved(definition, sound);
	}

	/** A content's sound filling the role, or null. Looks up the current catalog version of the definition. */
	public static @Nullable Resolved role(@Nullable DynamicContentDefinition definition, DynamicSoundRole role) {
		if (definition == null || definition.sounds().isEmpty()) return null;
		DynamicSound sound = DynamicSound.withRole(definition.sounds(), role);
		return sound == null ? null : new Resolved(definition, sound);
	}

	/** The playable event of a content's sound filling the role, or null (the caller keeps its vanilla sound). */
	public static @Nullable SoundEvent roleEvent(@Nullable DynamicContentDefinition definition, DynamicSoundRole role) {
		Resolved resolved = role(definition, role);
		return resolved == null ? null : resolved.event();
	}

	/** A registered vanilla or mod sound event, for {@code DynamicSounds.play} with a namespaced id. */
	static @Nullable SoundEvent registered(String reference) {
		Identifier id = Identifier.tryParse(reference);
		return id == null ? null : BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(null);
	}

	public static SoundSource source(DynamicSound sound) {
		return switch (sound.category()) {
			case "hostile" -> SoundSource.HOSTILE;
			case "neutral" -> SoundSource.NEUTRAL;
			case "player" -> SoundSource.PLAYERS;
			case "ambient" -> SoundSource.AMBIENT;
			case "weather" -> SoundSource.WEATHER;
			case "record" -> SoundSource.RECORDS;
			case "music" -> SoundSource.MUSIC;
			case "voice" -> SoundSource.VOICE;
			default -> SoundSource.BLOCKS;
		};
	}
}
