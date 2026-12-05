package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicTransportContext;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Per-block server work for connections and transport, called from the generated block entity's tick. */
public final class TransportRuntime {
	/** Connections are recomputed on neighbour changes; this re-check catches anything else (e.g. a neighbour's new id). */
	static final int LINK_RECHECK_TICKS = 40;
	/** Tank contents sync to clients at most this often, and only when the drawn level changes. */
	static final int TANK_SYNC_TICKS = 4;
	static final int TANK_SYNC_STEPS = 64;

	private TransportRuntime() {
	}

	public static void register() {
		TransportStorages.register();
		TransportCommands.register();
		ServerTickEvents.END_LEVEL_TICK.register(TransportNetworks::tickLevel);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TransportNetworks.clear());
	}

	public static void serverTick(ServerLevel level, BlockPos position, DynamicBlockEntity entity,
			DynamicContentDefinition definition) {
		if (definition.connections() == null && definition.transport() == null) return;
		TransportBlockState state = entity.transport();
		long time = level.getGameTime();
		Object catalog = DynamicContentCatalog.definitions();
		if (state.catalogSeen != catalog) {
			state.catalogSeen = catalog;
			state.linksDirty = true;
		}
		if (definition.connections() != null && (state.linksDirty || time >= state.nextLinkCheck)) {
			state.linksDirty = false;
			state.nextLinkCheck = time + LINK_RECHECK_TICKS + Math.floorMod(position.hashCode(), 8);
			int links = ConnectionRules.compute(level, position, definition);
			if (links != state.links()) {
				state.setLinks(links);
				entity.markTransportChanged();
				level.sendBlockUpdated(position, entity.getBlockState(), entity.getBlockState(), 3);
			}
		}
		DynamicTransportSpec spec = definition.transport();
		if (spec == null) return;
		if (spec.conduit() != null) {
			if (spec.conduit().networked()) ensureNetwork(level, position, state, spec.conduit().medium());
			return;
		}
		if (spec.tank() != null && time % 20 == 0) state.validateTank();
		if (DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.TRANSPORT_TICK)) {
			DynamicTransportContext context = DynamicTransportContext.at(level, position);
			if (context != null) DynamicBehaviorRegistry.transportTick(definition, context);
		}
		if (spec.tank() != null && spec.tank().showContents() && state.tankChanged && time >= state.nextTankSync) {
			state.tankChanged = false;
			long capacity = state.tankCapacityDroplets();
			int drawn = capacity == 0 ? 0 : (int) Math.ceil((double) state.tankDroplets() * TANK_SYNC_STEPS / capacity);
			String fluid = state.tankFluidName();
			int key = drawn * 31 + (fluid == null ? 0 : fluid.hashCode());
			if (key != state.syncedTankLevel) {
				state.syncedTankLevel = key;
				state.nextTankSync = time + TANK_SYNC_TICKS;
				level.sendBlockUpdated(position, entity.getBlockState(), entity.getBlockState(), 3);
			}
		}
	}

	private static void ensureNetwork(ServerLevel level, BlockPos position, TransportBlockState state,
			DynamicTransportMedium medium) {
		TransportNetwork[] networks = state.networks;
		if (networks == null) state.networks = networks = new TransportNetwork[DynamicTransportMedium.values().length];
		TransportNetwork network = networks[medium.ordinal()];
		if (network != null && network.valid) return;
		networks[medium.ordinal()] = TransportNetworks.of(level).ensure(position, medium);
	}

	/** A generated block appeared, vanished, loaded, or unloaded: networks around it rebuild. */
	public static void blockChanged(Level level, BlockPos position) {
		if (level instanceof ServerLevel server) {
			TransportNetworks networks = TransportNetworks.existing(server);
			if (networks != null) networks.invalidateAround(position);
		}
	}

	/** A neighbour of a generated block changed shape or identity. */
	public static void neighborChanged(Level level, BlockPos position, DynamicBlockEntity entity) {
		if (!(level instanceof ServerLevel server) || entity.contentId() == null) return;
		DynamicContentDefinition definition = DynamicContentCatalog.find(entity.contentId());
		if (definition == null || definition.connections() == null && definition.transport() == null) return;
		entity.transport().linksDirty = true;
		TransportNetworks networks = TransportNetworks.existing(server);
		if (networks != null) networks.invalidateAround(position);
	}

	/** The faces a block's model joins, model-local, for rendering and collision; 0 before the first sync. */
	public static int localLinks(DynamicBlockEntity entity, DynamicContentDefinition definition) {
		int links = entity.transport().links();
		if (links <= 0) return 0;
		return ConnectionGeometry.toLocal(links, definition.block().directional()
				? entity.getBlockState().getValue(com.yeyito.littlechemistry.content.DynamicCarrierBlock.FACING)
				: net.minecraft.core.Direction.NORTH);
	}
}
