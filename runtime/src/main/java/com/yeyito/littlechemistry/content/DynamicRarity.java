package com.yeyito.littlechemistry.content;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

import java.util.Locale;

/** Little Chemistry rarity tiers, including tiers above vanilla's epic ceiling. */
public enum DynamicRarity {
	COMMON("common", ChatFormatting.WHITE, Rarity.COMMON),
	UNCOMMON("uncommon", ChatFormatting.YELLOW, Rarity.UNCOMMON),
	RARE("rare", ChatFormatting.AQUA, Rarity.RARE),
	EPIC("epic", ChatFormatting.LIGHT_PURPLE, Rarity.EPIC),
	LEGENDARY("legendary", ChatFormatting.GOLD, Rarity.EPIC),
	MYTHICAL("mythical", ChatFormatting.RED, Rarity.EPIC);

	private final String serializedName;
	private final ChatFormatting color;
	private final Rarity vanillaRarity;
	private static volatile int[] palette;

	DynamicRarity(String serializedName, ChatFormatting color, Rarity vanillaRarity) {
		this.serializedName = serializedName;
		this.color = color;
		this.vanillaRarity = vanillaRarity;
	}

	public String serializedName() {
		return serializedName;
	}

	public ChatFormatting color() {
		return color;
	}

	/** Vanilla's data component has only four tiers, so higher tiers use EPIC mechanically. */
	public Rarity vanillaRarity() {
		return vanillaRarity;
	}

	/** Display colour (RGB) of this tier: the host's palette when one is set, else the tier's chat colour. */
	public int rgb() {
		int[] colors = palette;
		if (colors != null) return colors[ordinal()];
		TextColor legacy = TextColor.fromLegacyFormat(color);
		return legacy == null ? 0xFFFFFF : legacy.getValue();
	}

	/** "Common", "Rare", ... */
	public String label() {
		return Character.toUpperCase(serializedName.charAt(0)) + serializedName.substring(1);
	}

	/** The name style for this tier's content: its colour from {@link #rgb()}. */
	public Style nameStyle() {
		return Style.EMPTY.withColor(rgb());
	}

	/**
	 * A host's look: one RGB colour per tier, common to mythical (6 values), used for item names everywhere the
	 * runtime colours them (tooltips, chat, menus). Presentation only; null restores the default chat colours.
	 */
	public static void usePalette(int... rgb) {
		if (rgb != null && rgb.length != values().length) {
			throw new IllegalArgumentException("A rarity palette needs " + values().length + " colours");
		}
		palette = rgb == null ? null : rgb.clone();
	}

	/**
	 * The tier of any stack: an invention's own tier, else vanilla's rarity (common, uncommon, rare, epic), then each
	 * registered {@link StackModifier} in turn (e.g. a rolled modifier bumping a stack up a tier). Everything that shows
	 * a stack's tier (tooltip frame and line, slot tint) asks this.
	 */
	public static DynamicRarity of(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return COMMON;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		DynamicRarity tier = definition != null && definition.rarityTier() != null ? definition.rarityTier()
				: fromVanilla(stack.getRarity());
		for (StackModifier modifier : MODIFIERS) {
			DynamicRarity changed = modifier.tier(stack, tier);
			if (changed != null) tier = changed;
		}
		return tier;
	}

	/** Changes one stack's displayed tier; return {@code base} (or null) to leave it. Must be cheap: runs per frame. */
	@FunctionalInterface
	public interface StackModifier {
		DynamicRarity tier(ItemStack stack, DynamicRarity base);
	}

	private static final java.util.List<StackModifier> MODIFIERS = new java.util.concurrent.CopyOnWriteArrayList<>();

	public static void addStackModifier(StackModifier modifier) {
		MODIFIERS.add(java.util.Objects.requireNonNull(modifier));
	}

	/** One tier up (mythical stays mythical). */
	public DynamicRarity up() {
		return values()[Math.min(values().length - 1, ordinal() + 1)];
	}

	public static DynamicRarity parse(String value) {
		try {
			return valueOf(value.toUpperCase(Locale.ROOT));
		} catch (RuntimeException error) {
			throw new IllegalArgumentException("Unknown dynamic rarity: " + value, error);
		}
	}

	public static DynamicRarity fromVanilla(Rarity rarity) {
		return switch (rarity) {
			case COMMON -> COMMON;
			case UNCOMMON -> UNCOMMON;
			case RARE -> RARE;
			case EPIC -> EPIC;
		};
	}

	public static DynamicRarity fromProperties(DynamicBlockProperties block, DynamicItemProperties item,
			DynamicArmorProperties armor) {
		Rarity rarity = block != null ? block.rarity() : item != null ? item.rarity()
				: armor != null ? armor.rarity() : Rarity.COMMON;
		return fromVanilla(rarity);
	}
}
