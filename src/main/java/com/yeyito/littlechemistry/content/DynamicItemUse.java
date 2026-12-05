package com.yeyito.littlechemistry.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemUseAnimation;

/**
 * The {@code little_chemistry:use} item component: holding use on the item starts using it with {@code animation} (a
 * beam that fires while held, a charge that releases, a horn, a spyglass), for {@code seconds} or until released when
 * 0. The server calls {@code ItemUseTickBehavior} every tick of use, {@code ItemReleaseBehavior} when the player lets go
 * early, and {@code FinishUsingBehavior} when a timed use completes. The item is not consumed.
 */
public record DynamicItemUse(ItemUseAnimation animation, float seconds) {
	public static final int HOLD_TICKS = 72_000;
	public static final Codec<DynamicItemUse> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			ItemUseAnimation.CODEC.fieldOf("animation").forGetter(DynamicItemUse::animation),
			Codec.FLOAT.optionalFieldOf("seconds", 0F).forGetter(DynamicItemUse::seconds)
	).apply(instance, DynamicItemUse::new));
	public static final StreamCodec<ByteBuf, DynamicItemUse> STREAM_CODEC = StreamCodec.composite(
			ItemUseAnimation.STREAM_CODEC, DynamicItemUse::animation,
			ByteBufCodecs.FLOAT, DynamicItemUse::seconds,
			DynamicItemUse::new);

	public DynamicItemUse {
		if (animation == null) throw new IllegalArgumentException("Item use needs an animation (ItemUseAnimation.NONE for none)");
		if (!Float.isFinite(seconds) || seconds < 0F || seconds > 3600F) {
			throw new IllegalArgumentException("Item use seconds must be 0 (until released) to 3600");
		}
	}

	/** Used for as long as the player holds use. */
	public static DynamicItemUse hold(ItemUseAnimation animation) {
		return new DynamicItemUse(animation, 0F);
	}

	/** Used for {@code seconds}, then {@code FinishUsingBehavior} runs; releasing early calls ItemReleaseBehavior. */
	public static DynamicItemUse timed(ItemUseAnimation animation, float seconds) {
		return new DynamicItemUse(animation, seconds);
	}

	public int ticks() {
		return seconds <= 0F ? HOLD_TICKS : Math.max(1, Math.round(seconds * 20F));
	}
}
