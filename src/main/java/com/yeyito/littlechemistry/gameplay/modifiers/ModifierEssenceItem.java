package com.yeyito.littlechemistry.gameplay.modifiers;

import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.ModifierTarget;
import com.yeyito.littlechemistry.modifier.Modifiers;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * An Essence of one modifier: dropped by modified mobs, applied to gear at the Tinker's Bench. Which modifier is in
 * the {@code little_chemistry:essence} component; the tint and tooltip are set when the stack is made.
 */
public final class ModifierEssenceItem extends Item {
	public static DataComponentType<String> ESSENCE;

	public ModifierEssenceItem(Properties properties) {
		super(properties);
	}

	public static String modifier(ItemStack stack) {
		return ESSENCE == null ? null : stack.get(ESSENCE);
	}

	/** An essence stack of {@code spec}, coloured and described. */
	public static ItemStack of(Item item, DynamicModifierSpec spec) {
		ItemStack stack = new ItemStack(item);
		stack.set(ESSENCE, spec.id());
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(),
				List.of(0xFF000000 | spec.color())));
		List<Component> lines = new ArrayList<>();
		Style polarity = Style.EMPTY.withItalic(false).withColor(Modifiers.polarityColor(spec.polarity()));
		for (String line : spec.lines()) lines.add(Component.literal(line).withStyle(polarity));
		List<String> kinds = new ArrayList<>();
		for (ModifierTarget target : spec.itemTargets()) kinds.add(target.serializedName().toLowerCase(Locale.ROOT));
		if (!kinds.isEmpty()) {
			lines.add(Component.literal("For " + String.join(", ", kinds))
					.withStyle(Style.EMPTY.withItalic(false).withColor(0xA0A0A0)));
		}
		stack.set(DataComponents.LORE, new ItemLore(lines));
		return stack;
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
