package com.yeyito.littlechemistry.gameplay.modifiers;

import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.ModifierDisplay;
import com.yeyito.littlechemistry.modifier.ModifierTarget;
import com.yeyito.littlechemistry.modifier.Modifiers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * An Essence of one modifier: dropped by modified mobs, applied to gear at the Tinker's Bench. Which modifier is in
 * the {@code little_chemistry:essence} component; the tint is set when the stack is made and the tooltip follows the
 * modifier's current definition.
 */
public final class ModifierEssenceItem extends Item {
	static final int LINE_LENGTH = 40;
	public static DataComponentType<String> ESSENCE;

	public ModifierEssenceItem(Properties properties) {
		super(properties);
	}

	public static String modifier(ItemStack stack) {
		return ESSENCE == null ? null : stack.get(ESSENCE);
	}

	/** An essence stack of {@code spec}, coloured; its tooltip is read from the modifier when shown. */
	public static ItemStack of(Item item, DynamicModifierSpec spec) {
		ItemStack stack = new ItemStack(item);
		stack.set(ESSENCE, spec.id());
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(),
				List.of(0xFF000000 | spec.color())));
		return stack;
	}

	/** What the modifier does, wrapped to tooltip width. */
	static List<String> effects(DynamicModifierSpec spec) {
		List<String> lines = new ArrayList<>();
		for (String line : spec.lines()) lines.addAll(ModifierDisplay.wrap(line, LINE_LENGTH));
		return lines;
	}

	/** Which gear the modifier suits ("For melee, tool"), wrapped; empty for mob-only modifiers. */
	static List<String> suits(DynamicModifierSpec spec) {
		List<String> kinds = new ArrayList<>();
		for (ModifierTarget target : spec.itemTargets()) kinds.add(target.serializedName().toLowerCase(Locale.ROOT));
		return kinds.isEmpty() ? List.of() : ModifierDisplay.wrap("For " + String.join(", ", kinds), LINE_LENGTH);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> builder, TooltipFlag flag) {
		String id = modifier(stack);
		DynamicModifierSpec spec = id == null ? null : Modifiers.spec(id);
		if (spec == null) return;
		for (String line : effects(spec)) {
			builder.accept(Component.literal(line).withStyle(Modifiers.polarityColor(spec.polarity())));
		}
		for (String line : suits(spec)) builder.accept(Component.literal(line).withStyle(ChatFormatting.GRAY));
	}

	@Override
	public Component getName(ItemStack stack) {
		String id = modifier(stack);
		DynamicModifierSpec spec = id == null ? null : Modifiers.spec(id);
		if (spec == null) return super.getName(stack);
		MutableComponent name = Component.literal("Essence of ");
		return name.append(Component.literal(spec.name()).withColor(spec.color()));
	}
}
