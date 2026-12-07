package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

/**
 * A portal into a realm, built like a nether portal: an upright rectangular frame of {@code frame} blocks enclosing
 * an empty area 1x2 to 21x21, lit by using {@code activation} on the frame. Entering it takes the traveller to the
 * realm (and the portal on the realm side, built on arrival, back to where they came from).
 *
 * @param frame      frame block: {@code self}, {@code content:<generated block>}, or a block id (minecraft:crying_obsidian)
 * @param activation item that lights the frame: {@code self}, {@code content:<generated item>}, or an item id
 * @param consume    the activation item is used up (one item; damageable items lose durability instead)
 * @param color      portal tint (RGB)
 * @param particle   particle id drifting from the portal (minecraft:portal, minecraft:end_rod, minecraft:glow ...)
 * @param sound      sound event id played when lit and on travel (minecraft:block.portal.trigger,
 *                   minecraft:block.amethyst_block.resonate ...), or null for none
 * @param delayTicks how long a player stands in it before travelling (0-200; vanilla nether 80; creative is instant)
 */
public record DynamicRealmPortal(String frame, String activation, boolean consume, int color, String particle,
		@Nullable String sound, int delayTicks) {
	public DynamicRealmPortal {
		frame = RealmText.block(frame, "portal frame");
		if (frame.contains("[")) ValidationProblems.report("A portal frame is a block id without state");
		activation = RealmText.id(activation, "portal activation item", true);
		color = RealmText.rgb(color, "Portal color");
		particle = RealmText.id(particle == null ? "minecraft:portal" : particle, "portal particle", false);
		if (sound != null && sound.isBlank()) sound = null;
		if (sound != null) sound = RealmText.id(sound, "portal sound", false);
		if (delayTicks < 0 || delayTicks > 200) ValidationProblems.report("Portal delayTicks must be 0-200");
	}

	/** A frame of {@code frameBlock} lit with {@code activationItem}, purple with portal particles. */
	public static DynamicRealmPortal of(String frameBlock, String activationItem) {
		return new DynamicRealmPortal(frameBlock, activationItem, false, 0x8a4cff, "minecraft:portal",
				"minecraft:block.portal.trigger", 60);
	}

	public DynamicRealmPortal withColor(int rgb) {
		return new DynamicRealmPortal(frame, activation, consume, rgb, particle, sound, delayTicks);
	}

	public DynamicRealmPortal withParticle(String id) {
		return new DynamicRealmPortal(frame, activation, consume, color, id, sound, delayTicks);
	}

	public DynamicRealmPortal withSound(@Nullable String id) {
		return new DynamicRealmPortal(frame, activation, consume, color, particle, id, delayTicks);
	}

	public DynamicRealmPortal withDelay(int ticks) {
		return new DynamicRealmPortal(frame, activation, consume, color, particle, sound, ticks);
	}

	/** Use up the activation item when lighting. */
	public DynamicRealmPortal consumingActivation() {
		return new DynamicRealmPortal(frame, activation, true, color, particle, sound, delayTicks);
	}
}
