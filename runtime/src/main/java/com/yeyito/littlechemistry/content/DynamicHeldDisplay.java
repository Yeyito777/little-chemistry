package com.yeyito.littlechemistry.content;

import net.minecraft.world.item.ItemDisplayContext;

import java.util.EnumMap;
import java.util.Map;

/**
 * Where a held model sits in each display context. Defaults are Minecraft 26.3's own display transforms for the item
 * model each held type's carrier uses ({@code item/generated}, {@code handheld}, {@code handheld_rod}, {@code bow},
 * {@code crossbow}, {@code handheld_mace}, {@code spear_in_hand}), copied here so the headless preview and the game
 * place models identically. A null transform is Minecraft's {@code NO_TRANSFORM}: the icon box drawn unscaled.
 */
public final class DynamicHeldDisplay {
	/** Inventory view for models that opt into a 3D GUI: a slight three-quarter turn of the icon's front. */
	public static final DynamicHeldModel.Display GUI_3D = new DynamicHeldModel.Display(20, -30, 0, 0, 0, 0, 0.8F);

	private static final Map<DynamicHeldType, Map<ItemDisplayContext, DynamicHeldModel.Display>> DEFAULTS =
			new EnumMap<>(DynamicHeldType.class);

	static {
		for (DynamicHeldType type : DynamicHeldType.values()) {
			Map<ItemDisplayContext, DynamicHeldModel.Display> table = new EnumMap<>(ItemDisplayContext.class);
			// item/generated, inherited by every carrier model.
			table.put(ItemDisplayContext.GROUND, d(0, 0, 0, 0, 2, 0, 0.5F));
			table.put(ItemDisplayContext.HEAD, d(0, 180, 0, 0, 13, 7, 1));
			table.put(ItemDisplayContext.FIXED, d(0, 180, 0, 0, 0, 0, 1));
			hands(table, d(0, 0, 0, 0, 3, 1, 0.55F), null, d(0, -90, 25, 1.13F, 3.2F, 1.13F, 0.68F), null);
			switch (type) {
				case REGULAR -> { }
				case TOOL -> hands(table, d(0, -90, 55, 0, 4, 0.5F, 0.85F), d(0, 90, -55, 0, 4, 0.5F, 0.85F),
						d(0, -90, 25, 1.13F, 3.2F, 1.13F, 0.68F), d(0, 90, -25, 1.13F, 3.2F, 1.13F, 0.68F));
				case ROD -> hands(table, d(0, 90, 55, 0, 4, 2.5F, 0.85F), d(0, -90, -55, 0, 4, 2.5F, 0.85F),
						d(0, 90, 25, 0, 1.6F, 0.8F, 0.68F), d(0, -90, -25, 0, 1.6F, 0.8F, 0.68F));
				case BOW -> hands(table, d(-80, 260, -40, -1, -2, 2.5F, 0.9F), d(-80, -280, 40, -1, -2, 2.5F, 0.9F),
						d(0, -90, 25, 1.13F, 3.2F, 1.13F, 0.68F), d(0, 90, -25, 1.13F, 3.2F, 1.13F, 0.68F));
				case CROSSBOW -> hands(table, d(-90, 0, -60, 2, 0.1F, -3, 0.9F), d(-90, 0, 30, 2, 0.1F, -3, 0.9F),
						d(-90, 0, -55, 1.13F, 3.2F, 1.13F, 0.68F), d(-90, 0, 35, 1.13F, 3.2F, 1.13F, 0.68F));
				case MACE -> hands(table, d(0, -90, 55, 0, 4, 1, 1), d(0, 90, -55, 0, 4, 1, 1),
						d(0, -90, 25, 0, 3, 0.8F, 0.9F), d(0, 90, -25, 0, 3, 0.8F, 0.9F));
				case SPEAR -> hands(table,
						new DynamicHeldModel.Display(5, 270, -40, 0, 2, 2, 1.7F, 1.7F, 0.85F),
						new DynamicHeldModel.Display(5, -270, 40, 0, 2, 2, 1.7F, 1.7F, 0.85F),
						new DynamicHeldModel.Display(-20, 90, -35, 3.13F, 2, 0.13F, 1.36F, 1.36F, 0.68F),
						new DynamicHeldModel.Display(-20, -90, 35, 3.13F, 2, 0.13F, 1.36F, 1.36F, 0.68F));
			}
			DEFAULTS.put(type, table);
		}
	}

	private DynamicHeldDisplay() {
	}

	/**
	 * The transform a held model of this held type uses in {@code context}: the model's own override for that view
	 * (one value for both hands, which Minecraft mirrors for the left), else {@link #GUI_3D} for an opted-in GUI model,
	 * else the vanilla default. Null means Minecraft's untransformed icon box.
	 */
	public static DynamicHeldModel.Display resolve(DynamicHeldType type, DynamicHeldModel model, ItemDisplayContext context) {
		DynamicHeldView view = DynamicHeldView.of(context);
		if (view != null && model != null) {
			DynamicHeldModel.Display override = model.display().get(view);
			if (override != null) return override;
			if (view == DynamicHeldView.GUI && model.guiModel()) return GUI_3D;
		}
		return DEFAULTS.get(type).get(context);
	}

	/** The vanilla default alone, as the flat icon uses it. */
	public static DynamicHeldModel.Display vanilla(DynamicHeldType type, ItemDisplayContext context) {
		return DEFAULTS.get(type).get(context);
	}

	/** Translation in blocks then degrees then scale, as {@code ItemTransform} stores them; null for none. */
	public static float[] values(DynamicHeldModel.Display display) {
		return display == null ? null : display.values();
	}

	private static void hands(Map<ItemDisplayContext, DynamicHeldModel.Display> table,
			DynamicHeldModel.Display thirdRight, DynamicHeldModel.Display thirdLeft,
			DynamicHeldModel.Display firstRight, DynamicHeldModel.Display firstLeft) {
		table.put(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, thirdRight);
		table.put(ItemDisplayContext.THIRD_PERSON_LEFT_HAND, thirdLeft == null ? thirdRight : thirdLeft);
		table.put(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, firstRight);
		table.put(ItemDisplayContext.FIRST_PERSON_LEFT_HAND, firstLeft == null ? firstRight : firstLeft);
	}

	private static DynamicHeldModel.Display d(float rx, float ry, float rz, float tx, float ty, float tz, float scale) {
		return new DynamicHeldModel.Display(rx, ry, rz, tx, ty, tz, scale);
	}
}
