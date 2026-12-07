package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.dimension.DynamicDimensions;
import com.yeyito.littlechemistry.dimension.DynamicRealmPortal;
import com.yeyito.littlechemistry.dimension.RealmPortalBlock;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;

/** Binds invented realms into the connected server's synced registries on this client, and tints realm portals. */
public final class DimensionClient {
	private DimensionClient() {
	}

	public static void initialize() {
		DynamicDimensions.setClientTarget(new DynamicDimensions.ClientTarget() {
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

			@Override
			public void rebound(List<Integer> slots) {
				// Portal tints follow the realm bound to their slot; redraw so recoloured portals pick it up.
				Minecraft minecraft = Minecraft.getInstance();
				if (minecraft.level != null && minecraft.levelExtractor != null) minecraft.levelExtractor.allChanged();
			}
		});
		com.yeyito.littlechemistry.dimension.RealmStore.clientPoolGrowth = DimensionClient::growPool;
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
				com.yeyito.littlechemistry.dimension.RealmStore.Pool.TYPE, (payload, context) -> {
				});
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
				com.yeyito.littlechemistry.dimension.RealmStore.Payload.TYPE,
				(payload, context) -> context.client().execute(() -> com.yeyito.littlechemistry.dimension.RealmStore.acceptClient(payload)));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
				client.execute(() -> DynamicDimensions.applyClient(currentTarget())));
		ClientDisconnect.register((net.minecraft.client.Minecraft client) -> DynamicDimensions.clientDisconnected());
		BlockColorRegistry.register(List.of(new BlockTintSource() {
			@Override
			public int color(BlockState state) {
				return 0xFF000000 | portalColor(RealmPortalBlock.slotOf(state));
			}

			@Override
			public Set<Property<?>> relevantProperties() {
				return Set.of(RealmPortalBlock.SLOT, RealmPortalBlock.HIGH);
			}
		}), RealmPortalBlock.block());
	}

	/** Network thread, while decoding the server's pool size: grows this client's carriers on the client thread first. */
	private static void growPool(int size) {
		Minecraft minecraft = Minecraft.getInstance();
		Runnable grow = () -> {
			var connection = minecraft.getConnection();
			if (connection != null) {
				com.yeyito.littlechemistry.dimension.RealmCarrierPool.ensure(connection.registryAccess(), size, null);
			}
		};
		if (minecraft.isSameThread()) {
			grow.run();
			return;
		}
		try {
			minecraft.submit(grow).get(30, java.util.concurrent.TimeUnit.SECONDS);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		} catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
			throw new IllegalStateException("Could not grow the realm carriers to " + size, failure);
		}
	}

	private static DynamicDimensions.ClientTarget currentTarget() {
		return DynamicDimensions.clientTarget();
	}

	static int portalColor(int slot) {
		DynamicContentDefinition realm = DynamicDimensions.bySlot(slot);
		DynamicRealmPortal portal = realm == null ? null : realm.dimension().portal();
		return portal == null ? 0x8A4CFF : portal.color() & 0xFFFFFF;
	}
}
