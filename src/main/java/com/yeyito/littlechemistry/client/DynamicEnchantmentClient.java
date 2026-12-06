package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.enchantment.DynamicEnchantments;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import org.jspecify.annotations.Nullable;

/** Binds generated enchantments into the connected server's enchantment registry on this client. */
public final class DynamicEnchantmentClient {
	private DynamicEnchantmentClient() {
	}

	public static void initialize() {
		DynamicEnchantments.setClientTarget(new DynamicEnchantments.ClientTarget() {
			@Override
			public @Nullable RegistryAccess registryAccess() {
				var connection = Minecraft.getInstance().getConnection();
				return connection == null ? null : connection.registryAccess();
			}

			@Override
			public boolean isSameThread() {
				return Minecraft.getInstance().isSameThread();
			}

			@Override
			public void execute(Runnable task) {
				Minecraft.getInstance().execute(task);
			}
		});
		ClientDisconnect.register((net.minecraft.client.Minecraft client) -> DynamicEnchantments.clientDisconnected());
	}
}
