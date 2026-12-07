package com.yeyito.littlechemistry.player;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.attributes.Attribute;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Per-player, per-side bookkeeping of the active forms; recomputed once per tick by {@link PlayerFormRuntime}. */
public final class PlayerFormState {
	/** Active forms, oldest first. */
	List<ActiveForm> active = List.of();
	/** When this side first saw each equipment-triggered form on. */
	final Map<String, Long> since = new HashMap<>();
	/** Hitbox override from the newest shaped form, or null for vanilla dimensions. */
	EntityDimensions dimensions;
	ActiveForm shape;
	boolean glide;
	boolean fly;
	float flySpeed;
	/** Identity of the definitions last applied, to notice a form coming on, off, or being replaced. */
	List<Object> appliedIdentity;
	/** Server side: attribute modifiers this runtime added. */
	final List<Applied> modifiers = new ArrayList<>();

	record Applied(Holder<Attribute> attribute, Identifier id) {
	}

	public List<ActiveForm> active() {
		return active;
	}

	/** The form whose shape the player takes (the newest shaped one), or null. */
	public ActiveForm shape() {
		return shape;
	}

	public boolean glide() {
		return glide;
	}
}
