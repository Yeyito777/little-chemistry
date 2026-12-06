package com.yeyito.littlechemistry.client.ability;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.ability.AbilityClientState;
import com.yeyito.littlechemistry.ability.AbilityHudModel;
import com.yeyito.littlechemistry.ability.AbilityIndex;
import com.yeyito.littlechemistry.ability.AbilityPresence;
import com.yeyito.littlechemistry.ability.HudPainter;
import com.yeyito.littlechemistry.network.AbilityInputPayload;
import com.yeyito.littlechemistry.network.AbilityKeyPayload;
import com.yeyito.littlechemistry.network.AbilityStatePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;

/**
 * Client side of abilities: the four slot keys (each ability's default binding; per-ability bindings live in
 * {@link AbilityBinds}), the synced state, and the HUD layer. Visible pieces and ability slots are worked out once per tick; a frame only draws.
 */
public final class AbilityClient {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(LittleChemistry.id("abilities"));
	public static final KeyMapping[] KEYS = {
			KeyMappingHelper.registerKeyMapping(new KeyMapping("key.little_chemistry.ability_1", com.yeyito.littlechemistry.client.LittleChemistryKeys.ABILITIES[0], CATEGORY)),
			KeyMappingHelper.registerKeyMapping(new KeyMapping("key.little_chemistry.ability_2", com.yeyito.littlechemistry.client.LittleChemistryKeys.ABILITIES[1], CATEGORY)),
			KeyMappingHelper.registerKeyMapping(new KeyMapping("key.little_chemistry.ability_3", com.yeyito.littlechemistry.client.LittleChemistryKeys.ABILITIES[2], CATEGORY)),
			KeyMappingHelper.registerKeyMapping(new KeyMapping("key.little_chemistry.ability_4", com.yeyito.littlechemistry.client.LittleChemistryKeys.ABILITIES[3], CATEGORY))};
	private static final boolean[] SENT = new boolean[KEYS.length];
	private static List<HudPainter.Piece> pieces = List.of();
	private static List<HudPainter.AbilitySlot> slots = List.of();

	private AbilityClient() {
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(AbilityStatePayload.TYPE,
				(payload, context) -> AbilityClientState.accept(payload));
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			AbilityClientState.reset();
			java.util.Arrays.fill(SENT, false);
			AbilityBinds.forgetPressed();
			pieces = List.of();
			slots = List.of();
			ClientHud.clear(client);
		});
		ClientTickEvents.END_CLIENT_TICK.register(AbilityClient::tick);
		AbilityKeysEntry.initialize();
		com.yeyito.littlechemistry.client.hud.HudEditorEntry.initialize();
		HudElementRegistry.addLast(LittleChemistry.id("abilities"), AbilityClient::draw);
	}

	private static void tick(Minecraft client) {
		AbilityClientState.tick();
		LocalPlayer player = client.player;
		if (player == null) return;
		for (int i = 0; i < KEYS.length; i++) {
			boolean clicked = false;
			while (KEYS[i].consumeClick()) clicked = true;
			boolean down = KEYS[i].isDown() || clicked;
			if (down == SENT[i]) continue;
			if (AbilityBinds.perAbilityServer()) {
				// Only the held state: abilities fire from their own bindings (AbilityBinds).
				ClientPlayNetworking.send(AbilityInputPayload.slot(i + 1, down));
			} else if (ClientPlayNetworking.canSend(AbilityKeyPayload.TYPE)) {
				ClientPlayNetworking.send(new AbilityKeyPayload(i + 1, down));
			} else {
				continue;
			}
			SENT[i] = down;
			AbilityClientState.setKey(i + 1, down);
		}
		AbilityIndex index = AbilityIndex.current();
		ClientHud.tick(client, index);
		if (index.isEmpty()) {
			pieces = List.of();
			slots = List.of();
			return;
		}
		AbilityPresence presence = AbilityPresence.of(player);
		var state = AbilityClientState.state();
		long now = AbilityClientState.now();
		pieces = AbilityHudModel.pieces(index, presence, state, now);
		slots = AbilityHudModel.slots(index, presence, state, now, AbilityClient::keyLabel);
	}

	static String keyLabel(AbilityIndex.AbilityEntry entry) {
		return AbilityBinds.shortLabel(AbilityBinds.effective(entry));
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || pieces.isEmpty() && slots.isEmpty()) return;
		ClientHud.draw(client, graphics, delta, pieces, slots);
	}
}
