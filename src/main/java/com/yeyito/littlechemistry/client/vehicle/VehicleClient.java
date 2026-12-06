package com.yeyito.littlechemistry.client.vehicle;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.VehicleInput;
import com.yeyito.littlechemistry.content.DynamicVehicleEntity;
import com.yeyito.littlechemistry.content.DynamicVehicleMode;
import com.yeyito.littlechemistry.content.DynamicVehicleSpec;
import com.yeyito.littlechemistry.network.VehicleControlPayload;
import com.yeyito.littlechemistry.network.VehicleImpulsePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The pilot's side of native vehicles: local keys for the physics, extra controls to the server, and the HUD line. */
public final class VehicleClient {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(LittleChemistry.id("vehicles"));
	public static final KeyMapping ACTION_1 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.little_chemistry.vehicle_action_1", com.yeyito.littlechemistry.client.LittleChemistryKeys.VEHICLE_ACTION_1, CATEGORY));
	public static final KeyMapping ACTION_2 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.little_chemistry.vehicle_action_2", com.yeyito.littlechemistry.client.LittleChemistryKeys.VEHICLE_ACTION_2, CATEGORY));
	private static int sentVehicle = -1;
	private static float sentThrottle = -1.0F;
	private static int sentActions = -1;
	private static int ticksSinceSend;

	private VehicleClient() {
	}

	public static void initialize() {
		DynamicVehicleEntity.setLocalControls(pilot -> pilot instanceof LocalPlayer local
				? VehicleInput.of(local.input.keyPresses, ACTION_1.isDown(), ACTION_2.isDown())
				: VehicleInput.NONE);
		ClientTickEvents.END_CLIENT_TICK.register(VehicleClient::tick);
		ClientPlayNetworking.registerGlobalReceiver(VehicleImpulsePayload.TYPE, (payload, context) -> {
			var level = context.client().level;
			if (level != null && level.getEntity(payload.vehicle()) instanceof DynamicVehicleEntity vehicle) {
				vehicle.receiveImpulse(new Vec3(payload.x(), payload.y(), payload.z()));
			}
		});
		HudElementRegistry.addLast(LittleChemistry.id("vehicle"), VehicleClient::drawHud);
	}

	/** Sends the action keys and throttle when they change, and once a second so a lost update heals. */
	private static void tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || !(player.getVehicle() instanceof DynamicVehicleEntity vehicle)
				|| vehicle.getControllingPassenger() != player) {
			sentVehicle = -1;
			return;
		}
		int actions = (held(ACTION_1) ? 1 : 0) | (held(ACTION_2) ? 2 : 0);
		ticksSinceSend++;
		if (vehicle.getId() != sentVehicle || vehicle.throttle() != sentThrottle || actions != sentActions
				|| ticksSinceSend >= 20) {
			ClientPlayNetworking.send(new VehicleControlPayload(vehicle.getId(), vehicle.throttle(),
					(actions & 1) != 0, (actions & 2) != 0));
			sentVehicle = vehicle.getId();
			sentThrottle = vehicle.throttle();
			sentActions = actions;
			ticksSinceSend = 0;
		}
	}

	/** A tap shorter than a client tick still counts as one tick held. */
	private static boolean held(KeyMapping key) {
		boolean clicked = false;
		while (key.consumeClick()) clicked = true;
		return key.isDown() || clicked;
	}

	private static void drawHud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null
				|| !(client.player.getVehicle() instanceof DynamicVehicleEntity vehicle)) {
			return;
		}
		DynamicVehicleSpec spec = vehicle.spec();
		if (spec == null) return;
		List<String> parts = new ArrayList<>();
		if (!vehicle.hud().isEmpty()) parts.add(vehicle.hud());
		if (spec.mode() == DynamicVehicleMode.PLANE && vehicle.getControllingPassenger() == client.player) {
			parts.add("Throttle " + Math.round(vehicle.throttle() * 100.0F) + "%");
		}
		if (spec.fuel() != null) {
			parts.add("Fuel " + Math.round(100.0 * vehicle.energy() / spec.fuel().capacity()) + "%");
		}
		if (parts.isEmpty()) return;
		String line = String.join("   ", parts);
		int x = (graphics.guiWidth() - client.font.width(line)) / 2;
		int y = graphics.guiHeight() - 82;
		// Where the player put it in the HUD layout editor.
		if (!com.yeyito.littlechemistry.client.hud.HudLayouts.begin(graphics,
				com.yeyito.littlechemistry.ability.layout.HudLayoutStore.VEHICLE,
				new com.yeyito.littlechemistry.ability.layout.HudRect(x, y, client.font.width(line), 9))) {
			return;
		}
		graphics.text(client.font, line, x, y, 0xFFFFFFFF, true);
		com.yeyito.littlechemistry.client.hud.HudLayouts.end(graphics);
	}
}
