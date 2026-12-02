package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.component.InstrumentComponent;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.PotDecorations;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Identity used to match a hovered stack against recipe slots. Generated content is identified by its
 * logical content ID rather than its shared carrier item. {@link #key} adds the components that make a
 * distinct variant (potion, enchantments, dye colour, firework, banner, pot sherds, stew, horn), so a
 * red leather helmet or a Sharpness III book finds its own recipes; {@link #baseKey} ignores them.
 */
public final class ViewerKeys {
	private ViewerKeys() {
	}

	public static String key(ItemStack stack) {
		String base = baseKey(stack);
		if (base.isEmpty() || base.startsWith("content:")) return base;
		String variant = variant(stack);
		return variant.isEmpty() ? base : base + "|" + variant;
	}

	public static String baseKey(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return "";
		Identifier content = DynamicContentObjects.CONTENT_ID == null ? null : stack.get(DynamicContentObjects.CONTENT_ID);
		if (content != null) return "content:" + content;
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/** The content name of a generated stack, or null for ordinary items. */
	public static String contentName(ItemStack stack) {
		if (stack == null || stack.isEmpty() || DynamicContentObjects.CONTENT_ID == null) return null;
		Identifier content = stack.get(DynamicContentObjects.CONTENT_ID);
		return content == null ? null : content.getPath();
	}

	static String variant(ItemStack stack) {
		List<String> parts = new ArrayList<>();
		PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
		if (potion != null && potion.potion().isPresent()) parts.add("potion=" + potion.potion().get().getRegisteredName());
		ItemEnchantments stored = stack.get(DataComponents.STORED_ENCHANTMENTS);
		if (stored != null && !stored.isEmpty()) parts.add("stored=" + enchantments(stored));
		ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
		if (enchantments != null && !enchantments.isEmpty()) parts.add("ench=" + enchantments(enchantments));
		DyedItemColor dyed = stack.get(DataComponents.DYED_COLOR);
		if (dyed != null) parts.add("dyed=" + Integer.toHexString(dyed.rgb() & 0xFFFFFF));
		Fireworks fireworks = stack.get(DataComponents.FIREWORKS);
		if (fireworks != null) {
			StringBuilder value = new StringBuilder("flight=").append(fireworks.flightDuration());
			for (FireworkExplosion explosion : fireworks.explosions()) value.append(';').append(explosion(explosion));
			parts.add(value.toString());
		}
		FireworkExplosion explosion = stack.get(DataComponents.FIREWORK_EXPLOSION);
		if (explosion != null) parts.add("star=" + explosion(explosion));
		BannerPatternLayers banner = stack.get(DataComponents.BANNER_PATTERNS);
		if (banner != null && !banner.layers().isEmpty()) {
			StringBuilder value = new StringBuilder("banner=");
			for (BannerPatternLayers.Layer layer : banner.layers()) {
				value.append(layer.pattern().getRegisteredName()).append('@').append(layer.color().getSerializedName()).append(',');
			}
			parts.add(value.toString());
		}
		var baseColor = stack.get(DataComponents.BASE_COLOR);
		if (baseColor != null) parts.add("base=" + baseColor.getSerializedName());
		PotDecorations pot = stack.get(DataComponents.POT_DECORATIONS);
		if (pot != null && !pot.equals(PotDecorations.EMPTY)) {
			parts.add("pot=" + sherd(pot.back()) + "," + sherd(pot.left()) + "," + sherd(pot.right()) + "," + sherd(pot.front()));
		}
		SuspiciousStewEffects stew = stack.get(DataComponents.SUSPICIOUS_STEW_EFFECTS);
		if (stew != null && !stew.effects().isEmpty()) {
			StringBuilder value = new StringBuilder("stew=");
			for (SuspiciousStewEffects.Entry entry : stew.effects()) {
				value.append(entry.effect().getRegisteredName()).append(':').append(entry.duration()).append(',');
			}
			parts.add(value.toString());
		}
		InstrumentComponent instrument = stack.get(DataComponents.INSTRUMENT);
		if (instrument != null) parts.add("horn=" + instrument.instrument().getRegisteredName());
		return String.join("|", parts);
	}

	private static String enchantments(ItemEnchantments enchantments) {
		List<String> entries = new ArrayList<>();
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
			entries.add(entry.getKey().getRegisteredName() + ":" + entry.getIntValue());
		}
		entries.sort(null);
		return String.join(",", entries);
	}

	private static String explosion(FireworkExplosion explosion) {
		return explosion.shape().getSerializedName() + colors(explosion.colors()) + "/" + colors(explosion.fadeColors())
				+ (explosion.hasTrail() ? "+trail" : "") + (explosion.hasTwinkle() ? "+twinkle" : "");
	}

	private static String colors(IntList colors) {
		StringBuilder value = new StringBuilder("[");
		for (int index = 0; index < colors.size(); index++) {
			if (index > 0) value.append(',');
			value.append(Integer.toHexString(colors.getInt(index) & 0xFFFFFF));
		}
		return value.append(']').toString();
	}

	private static String sherd(Optional<ItemStackTemplate> sherd) {
		return sherd.map(template -> template.item().getRegisteredName()).orElse("brick");
	}
}
