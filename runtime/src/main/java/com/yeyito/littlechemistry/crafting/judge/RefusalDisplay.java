package com.yeyito.littlechemistry.crafting.judge;

import com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/**
 * The refusal shown on a result slot: the rejection barrier (it cannot be taken, like a workstation rejection) with
 * the judge's reason and what is missing listed, existing things in white and not-yet-existing ones (goals) in gold.
 */
public final class RefusalDisplay {
	private static final int LINE = 42;

	private RefusalDisplay() {
	}

	public static ItemStack stack(Judgement judgement) {
		ItemStack stack = new ItemStack(Items.BARRIER);
		stack.set(DataComponents.CUSTOM_NAME,
				Component.literal(WorkstationRecipeRejection.DISPLAY_NAME).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
		List<Component> lore = new ArrayList<>();
		lore.add(Component.literal("Refused").withStyle(ChatFormatting.DARK_RED));
		for (String line : wrap(judgement.reason())) lore.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
		List<Requirement> needs = judgement.orderedNeeds();
		if (!needs.isEmpty()) {
			lore.add(Component.literal("Needs:").withStyle(ChatFormatting.DARK_RED));
			for (Requirement need : needs) {
				String kind = switch (need.kind()) {
					case STATION -> "station";
					case TIER -> "better station";
					case INGREDIENT -> "ingredient";
					case OTHER -> "";
				};
				String suffix = need.exists() ? "" : " (new)";
				lore.add(Component.literal(" • " + need.name() + suffix)
						.withStyle(need.exists() ? ChatFormatting.WHITE : ChatFormatting.GOLD)
						.append(kind.isEmpty() ? Component.empty()
								: Component.literal("  " + kind).withStyle(ChatFormatting.DARK_GRAY)));
			}
		}
		stack.set(DataComponents.LORE, new ItemLore(lore));
		stack.set(DataComponents.CREATIVE_SLOT_LOCK, Unit.INSTANCE);
		return stack;
	}

	private static List<String> wrap(String value) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : value.split(" +")) {
			if (!line.isEmpty() && line.length() + 1 + word.length() > LINE) {
				lines.add(line.toString());
				line.setLength(0);
			}
			if (!line.isEmpty()) line.append(' ');
			line.append(word);
		}
		if (!line.isEmpty()) lines.add(line.toString());
		return lines;
	}
}
