package com.yeyito.littlechemistry.npc;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.TagValueInput;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * How nearby players hear an NPC: a speech bubble (a vanilla text display that follows the NPC's head, so every client
 * draws it with no mod code) and a chat line for players within {@link NpcConfig#chatRange()}. Bubbles are never
 * saved: any left in a chunk when the server stopped is removed as it loads.
 */
public final class NpcSpeech {
	public static final String BUBBLE_TAG = "little_chemistry_npc_bubble";
	private static final Map<UUID, Bubble> BUBBLES = new HashMap<>();

	private NpcSpeech() {
	}

	private record Bubble(Entity npc, Display.TextDisplay display, long expiresAt) {
	}

	/** Says {@code text} aloud: bubble over {@code npc} and chat to players in range. */
	public static void say(ServerLevel level, Entity npc, String speaker, String text, NpcConfig config,
			ServerPlayer listener) {
		if (config.bubbles()) bubble(level, npc, text, 40 + Math.min(200, text.length() * 2));
		Component line = Component.literal(speaker).withStyle(ChatFormatting.GOLD)
				.append(Component.literal(": " + text).withStyle(ChatFormatting.WHITE));
		double range = config.chatRange();
		for (ServerPlayer player : level.players()) {
			boolean near = range > 0 && player.distanceToSqr(npc) <= range * range;
			if (near || player == listener) player.sendSystemMessage(line);
		}
	}

	/** Shows a bubble over {@code npc} for {@code ticks}, replacing its current one. */
	public static void bubble(ServerLevel level, Entity npc, String text, int ticks) {
		Bubble current = BUBBLES.get(npc.getUUID());
		Display.TextDisplay display = current == null || current.display.isRemoved() ? null : current.display;
		if (display != null) display.discard();
		display = create(level, npc, text);
		if (display == null) return;
		// Registered first: adding it fires ENTITY_LOAD, which removes bubbles it does not know (stale ones).
		BUBBLES.put(npc.getUUID(), new Bubble(npc, display, level.getGameTime() + ticks));
		level.addFreshEntity(display);
	}

	public static void clear(Entity npc) {
		Bubble bubble = BUBBLES.remove(npc.getUUID());
		if (bubble != null) bubble.display.discard();
	}

	private static Display.TextDisplay create(ServerLevel level, Entity npc, String text) {
		Display.TextDisplay display = new Display.TextDisplay(net.minecraft.world.entity.EntityTypes.TEXT_DISPLAY, level);
		CompoundTag tag = new CompoundTag();
		tag.putString("text", text);
		tag.putString("billboard", "center");
		tag.putInt("line_width", 160);
		tag.putInt("background", 0xA0101010);
		tag.putInt("teleport_duration", 2);
		tag.putFloat("view_range", 0.5F);
		CompoundTag transformation = new CompoundTag();
		transformation.put("translation", floats(0, 0, 0));
		transformation.put("left_rotation", floats(0, 0, 0, 1));
		transformation.put("scale", floats(0.8F, 0.8F, 0.8F));
		transformation.put("right_rotation", floats(0, 0, 0, 1));
		tag.put("transformation", transformation);
		ListTag tags = new ListTag();
		tags.add(net.minecraft.nbt.StringTag.valueOf(BUBBLE_TAG));
		tag.put("Tags", tags);
		try {
			display.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		} catch (RuntimeException failure) {
			return null;
		}
		display.addTag(BUBBLE_TAG);
		place(display, npc);
		return display;
	}

	private static ListTag floats(float... values) {
		ListTag list = new ListTag();
		for (float value : values) list.add(FloatTag.valueOf(value));
		return list;
	}

	private static void place(Display.TextDisplay display, Entity npc) {
		display.setPos(npc.getX(), npc.getY() + npc.getBbHeight() + 0.45, npc.getZ());
	}

	/** Moves bubbles with their NPCs and removes expired ones. */
	public static void tick(long gameTime) {
		for (Iterator<Bubble> iterator = BUBBLES.values().iterator(); iterator.hasNext(); ) {
			Bubble bubble = iterator.next();
			if (bubble.display.isRemoved() || bubble.npc.isRemoved() || gameTime >= bubble.expiresAt
					|| bubble.npc.level() != bubble.display.level()) {
				bubble.display.discard();
				iterator.remove();
				continue;
			}
			place(bubble.display, bubble.npc);
		}
	}

	public static void clearAll() {
		BUBBLES.values().forEach(bubble -> bubble.display.discard());
		BUBBLES.clear();
	}

	/** A bubble saved with a chunk (server stopped while it showed) is removed as it loads. */
	public static boolean isStaleBubble(Entity entity) {
		return entity instanceof Display.TextDisplay && entity.entityTags().contains(BUBBLE_TAG)
				&& BUBBLES.values().stream().noneMatch(bubble -> bubble.display == entity);
	}
}
