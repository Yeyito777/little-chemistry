package com.yeyito.littlechemistry.modifier.client;

import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.ModifierData;
import com.yeyito.littlechemistry.modifier.ModifierDisplay;
import com.yeyito.littlechemistry.modifier.Modifiers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client side of modifiers: item tooltip lines, the crosshair name tag, and the capped outline. The outline set is
 * chosen once per client tick (the nearest modified mobs in range the player can see, at most the host's cap), so the
 * per-frame cost is one map lookup per rendered entity.
 */
public final class ModifierClient {
	private static final int WRAP = 48;
	private static Map<Entity, Integer> outlined = Map.of();

	private ModifierClient() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (stack.isEmpty() || Modifiers.COMPONENT == null || !Modifiers.display().tooltips()) return;
			ModifierData data = stack.get(Modifiers.COMPONENT);
			if (data == null || data.isEmpty()) return;
			List<Component> added = new ArrayList<>();
			long now = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
			for (ModifierData.Entry entry : data.list()) {
				DynamicModifierSpec spec = Modifiers.spec(entry.id());
				if (spec == null) continue;
				added.addAll(lines(spec, entry, now));
			}
			int at = Math.min(lines.size(), 1);
			lines.addAll(at, added);
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> chooseOutlines(client));
	}

	/** Tooltip lines for one modifier: its coloured name and what it does, in its polarity's colour. */
	public static List<Component> lines(DynamicModifierSpec spec, ModifierData.Entry entry, long now) {
		List<Component> result = new ArrayList<>();
		List<String> text = spec.lines();
		MutableComponent head = Component.empty().append(Modifiers.name(spec, entry.stacks()));
		if (!entry.permanent()) {
			long left = Math.max(0, entry.until() - now) / 20;
			head.append(Component.literal(String.format(" (%d:%02d)", left / 60, left % 60)).withStyle(ChatFormatting.DARK_GRAY));
		}
		if (text.size() == 1 && head.getString().length() + text.getFirst().length() + 2 <= WRAP) {
			head.append(Component.literal(": " + text.getFirst()).withStyle(Modifiers.polarityColor(spec.polarity())));
			result.add(head);
			return result;
		}
		result.add(head);
		for (String line : text) {
			for (String part : ModifierDisplay.wrap(line, WRAP - 2)) {
				result.add(Component.literal("  " + part).withStyle(Modifiers.polarityColor(spec.polarity())));
			}
		}
		return result;
	}

	/** Outline colour for this entity this frame, or 0. */
	public static int outline(Entity entity) {
		Integer color = outlined.get(entity);
		return color == null ? 0 : color;
	}

	/** Whether a modified mob shows its name tag: the crosshair is on it and the host wants name tags. */
	public static boolean showName(Mob mob, double distanceSq) {
		ModifierDisplay display = Modifiers.display();
		if (!display.nameplates() || Modifiers.ENTITY == null || distanceSq > 32 * 32) return false;
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.crosshairPickEntity == mob && !Modifiers.data(mob).isEmpty();
	}

	private static void chooseOutlines(Minecraft client) {
		ModifierDisplay display = Modifiers.display();
		if (!display.outline() || client.level == null || client.player == null || Modifiers.ENTITY == null
				|| display.outlineMax() == 0) {
			if (!outlined.isEmpty()) outlined = Map.of();
			return;
		}
		Player player = client.player;
		double range = display.outlineRange();
		List<LivingEntity> candidates = new ArrayList<>();
		for (Entity entity : client.level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity living) || entity instanceof Player || entity.isInvisible()) continue;
			if (entity.distanceToSqr(player) > range * range) continue;
			if (Modifiers.data(living).isEmpty()) continue;
			candidates.add(living);
		}
		if (candidates.isEmpty()) {
			if (!outlined.isEmpty()) outlined = Map.of();
			return;
		}
		candidates.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(player)));
		Map<Entity, Integer> next = new IdentityHashMap<>();
		for (LivingEntity entity : candidates) {
			if (next.size() >= display.outlineMax()) break;
			if (!player.hasLineOfSight(entity)) continue;
			int color = Modifiers.color(Modifiers.data(entity));
			if (color >= 0) next.put(entity, ARGB.opaque(color));
		}
		outlined = next;
	}
}
