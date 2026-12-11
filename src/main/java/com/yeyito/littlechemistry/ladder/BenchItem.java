package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.station.StationProfile;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** A bench's item: says what the bench is for, how deep it goes, and what it needs. */
public final class BenchItem extends BlockItem {
	private final LadderTier tier;

	public BenchItem(BenchBlock block, Properties properties) {
		super(block, properties);
		this.tier = block.tier();
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.literal(description()).withStyle(ChatFormatting.GRAY));
		builder.accept(Component.literal("Tier " + tier.tier + " station: makes things "
				+ (tier.depthCap == StationProfile.UNCAPPED ? "of any depth" : "up to " + tier.depthCap + " crafts deep") + ", " + (int) tier.speed + "x as fast as the crafting table").withStyle(ChatFormatting.DARK_AQUA));
		builder.accept(Component.literal("Draws " + tier.chargePerTick + " charge per tick while working (cables)")
				.withStyle(ChatFormatting.DARK_AQUA));
	}

	private String description() {
		return switch (tier) {
			case POWERED_WORKBENCH -> "A crafting table with an iron frame and an electric motor: no more cranking.";
			case PRECISION_FABRICATOR -> "Dark steel, gold contacts and a lens head for fine parts and electronics.";
			case ASSEMBLER -> "Lay out a recipe once; hoppers above and beside feed it, it crafts on its own, and hoppers "
					+ "below take the results. Sneak-use with an empty hand to empty it.";
		};
	}
}
