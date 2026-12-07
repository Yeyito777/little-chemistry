package com.yeyito.littlechemistry.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * The {@code little_chemistry:item_bar} component: the bar under the slot shows {@code state.<state>} (set with
 * {@link DynamicHeldState#set}) out of {@code max} instead of durability: fuel, heat, charge, ammunition. Hidden while
 * the value is 0 unless {@code showEmpty}. {@code rgb} 0 uses the durability colours (green full, red empty).
 */
public record DynamicItemBar(String state, float max, int rgb, boolean showEmpty) {
	public static final Codec<DynamicItemBar> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("state").forGetter(DynamicItemBar::state),
			Codec.FLOAT.fieldOf("max").forGetter(DynamicItemBar::max),
			Codec.INT.optionalFieldOf("rgb", 0).forGetter(DynamicItemBar::rgb),
			Codec.BOOL.optionalFieldOf("show_empty", false).forGetter(DynamicItemBar::showEmpty)
	).apply(instance, DynamicItemBar::new));
	public static final StreamCodec<ByteBuf, DynamicItemBar> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, DynamicItemBar::state,
			ByteBufCodecs.FLOAT, DynamicItemBar::max,
			ByteBufCodecs.INT, DynamicItemBar::rgb,
			ByteBufCodecs.BOOL, DynamicItemBar::showEmpty,
			DynamicItemBar::new);

	public DynamicItemBar {
		if (state == null || !state.matches("[a-z][a-z0-9_]{0,31}")) {
			throw new IllegalArgumentException("Item bar state must match [a-z][a-z0-9_]{0,31}");
		}
		if (!Float.isFinite(max) || max <= 0F) throw new IllegalArgumentException("Item bar max must be positive");
		rgb &= 0xFFFFFF;
	}

	public DynamicItemBar(String state, float max, int rgb) {
		this(state, max, rgb, false);
	}

	public float fraction(ItemStack stack) {
		return Mth.clamp((float) DynamicHeldState.get(stack, state) / max, 0F, 1F);
	}

	public boolean visible(ItemStack stack) {
		return showEmpty || DynamicHeldState.get(stack, state) > 0;
	}

	public int width(ItemStack stack) {
		return Math.round(fraction(stack) * 13F);
	}

	public int color(ItemStack stack) {
		return rgb != 0 ? rgb : Mth.hsvToRgb(fraction(stack) / 3F, 1F, 1F);
	}
}
