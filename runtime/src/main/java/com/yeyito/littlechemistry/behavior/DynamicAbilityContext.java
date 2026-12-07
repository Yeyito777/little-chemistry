package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.ability.Abilities;
import com.yeyito.littlechemistry.ability.DynamicAbilityScope;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Server-side context of one ability activation. {@code ability} is the local id; {@code source} says how the player
 * has it (held, worn, carried, riding, granted, always); {@code stack} is the content's stack that granted it (empty when
 * granted or always) and {@code hand} its hand when held; {@code key} is the pressed key slot (0 for use or a call from
 * behavior). Meter, value, text, and timer helpers take this content's local ids or {@code other_content:id}.
 */
public record DynamicAbilityContext(
		ServerLevel level,
		ServerPlayer player,
		DynamicContentDefinition definition,
		String ability,
		DynamicAbilityScope source,
		ItemStack stack,
		@Nullable InteractionHand hand,
		int key
) {
	public double meter(String meter) {
		return Abilities.meter(player, definition, meter);
	}

	/** Adds (or with a negative amount removes) and returns the clamped new value. */
	public double addMeter(String meter, double amount) {
		return Abilities.addMeter(player, definition, meter, amount);
	}

	public void setMeter(String meter, double value) {
		Abilities.setMeter(player, definition, meter, value);
	}

	public void setValue(String name, double value) {
		Abilities.setValue(player, definition, name, value);
	}

	public void setText(String name, String text) {
		Abilities.setText(player, definition, name, text);
	}

	public void setTimer(String name, int ticks) {
		Abilities.setTimer(player, definition, name, ticks);
	}

	/** The player's look direction (unit vector). */
	public Vec3 look() {
		return player.getLookAngle();
	}

	public Vec3 eyePosition() {
		return player.getEyePosition();
	}
}
