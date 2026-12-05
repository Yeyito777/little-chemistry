package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Every generated block shares one carrier block whose {@code getSoundType(state)} has no position, so the few
 * places that play block sounds (breaking, mining hits, footsteps, placing) set the content they are playing for in
 * a thread-local first. While it is set, the carrier returns a {@link SoundType} carrying the content's
 * {@code block.*} role sounds, pitched so the call site's own pitch factor plays them as authored.
 */
public final class DynamicBlockSounds {
	private static final ThreadLocal<Context> CONTEXT = new ThreadLocal<>();
	private static final int REMEMBERED = 64;
	/** Content of recently replaced generated blocks by position (client), for break sounds that arrive late. */
	private static final java.util.Map<Long, Identifier> RECENT = java.util.Collections.synchronizedMap(
			new java.util.LinkedHashMap<>(REMEMBERED, 0.75F, true) {
				@Override
				protected boolean removeEldestEntry(java.util.Map.Entry<Long, Identifier> eldest) {
					return size() > REMEMBERED;
				}
			});

	private DynamicBlockSounds() {
	}

	private record Context(DynamicContentDefinition definition, DynamicSoundRole role) {
	}

	/** Sets the context from the generated block at {@code pos}, if it has a sound for the role. */
	public static void enter(@Nullable BlockGetter level, @Nullable BlockPos pos, @Nullable BlockState state,
			DynamicSoundRole role) {
		CONTEXT.remove();
		if (level == null || pos == null || state == null || !state.is(DynamicContentObjects.BLOCK)) return;
		Identifier content = level.getBlockEntity(pos) instanceof DynamicBlockEntity entity ? entity.contentId() : null;
		if (content == null) content = RECENT.get(pos.asLong());
		if (content != null) enter(DynamicContentCatalog.find(content), role);
	}

	/** Remembers the content of a generated block that is about to be replaced. */
	public static void remember(BlockPos pos, Identifier content) {
		RECENT.put(pos.asLong(), content);
	}

	public static void enter(@Nullable DynamicContentDefinition definition, DynamicSoundRole role) {
		if (definition == null || DynamicSoundEvents.role(definition, role) == null) {
			CONTEXT.remove();
			return;
		}
		CONTEXT.set(new Context(definition, role));
	}

	public static void exit() {
		CONTEXT.remove();
	}

	/** The sound type the carrier reports inside a context, or {@code base} outside one. */
	public static SoundType soundType(SoundType base) {
		Context context = CONTEXT.get();
		if (context == null) return base;
		SoundEvent custom = DynamicSoundEvents.roleEvent(context.definition(), context.role());
		if (custom == null) return base;
		// Break and place play at pitch * 0.8 and volume (v + 1) / 2, mining hits at pitch * 0.5 and (v + 1) / 8,
		// steps at pitch and v * 0.15: these factors land them at the authored pitch and at volume 1 (hits 0.5).
		float pitch = switch (context.role()) {
			case BLOCK_BREAK, BLOCK_PLACE -> 1.25F;
			case BLOCK_HIT -> 2.0F;
			default -> 1.0F;
		};
		float volume = switch (context.role()) {
			case BLOCK_HIT -> 3.0F;
			case BLOCK_STEP -> 1.0F / 0.15F;
			default -> 1.0F;
		};
		return new SoundType(volume, pitch,
				context.role() == DynamicSoundRole.BLOCK_BREAK ? custom : base.getBreakSound(),
				context.role() == DynamicSoundRole.BLOCK_STEP ? custom : base.getStepSound(),
				context.role() == DynamicSoundRole.BLOCK_PLACE ? custom : base.getPlaceSound(),
				context.role() == DynamicSoundRole.BLOCK_HIT ? custom : base.getHitSound(),
				base.getFallSound());
	}
}
