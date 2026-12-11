package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.network.OpenCreationScreenPayload;
import com.yeyito.littlechemistry.network.OpenDeletionScreenPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Little Chemistry's client: the runtime's client side plus its own screens, viewer, space and HUD. */
public final class LittleChemistryClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		RuntimeClientBootstrap.initialize();
		StationScreenButton.register();
		com.yeyito.littlechemistry.client.ladder.StationWorkStub.register();
		com.yeyito.littlechemistry.client.craft.CraftRequestBox.register();
		com.yeyito.littlechemistry.client.craft.BenchWishScreen.register();
		com.yeyito.littlechemistry.client.craft.BenchWishChat.register();
		InventoryTweaks.register();
		com.yeyito.littlechemistry.client.viewer.RecipeViewerClient.initialize();
		com.yeyito.littlechemistry.client.viewer.ChemistryTreeClient.initialize();
		com.yeyito.littlechemistry.client.space.SpaceClient.initialize();
		com.yeyito.littlechemistry.client.food.FoodHudClient.initialize();
		TableItemsClient.initialize();
		com.yeyito.littlechemistry.client.realism.ItemDescriptions.register();
		ClientPlayNetworking.registerGlobalReceiver(OpenCreationScreenPayload.TYPE,
				(payload, context) -> context.client().gui.setScreen(new WandCreationScreen()));
		ClientPlayNetworking.registerGlobalReceiver(OpenDeletionScreenPayload.TYPE,
				(payload, context) -> context.client().gui.setScreen(new WandDeletionScreen()));
	}
}
