package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.FilteringStorage;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * Fabric transfer-API views of generated blocks, so vanilla hoppers, other mods' pipes, and this mod's networks all
 * reach the same buffers. A face with a port exposes the buffer by the port's mode; a block that declares ports of a
 * medium hides that medium on its other faces.
 */
public final class TransportStorages {
	private TransportStorages() {
	}

	public static void register() {
		FluidStorage.SIDED.registerForBlockEntity(TransportStorages::fluid,
				com.yeyito.littlechemistry.content.DynamicContentObjects.BLOCK_ENTITY_TYPE);
	}

	static @Nullable DynamicContentDefinition definition(DynamicBlockEntity blockEntity) {
		return blockEntity.contentId() == null ? null : DynamicContentCatalog.find(blockEntity.contentId());
	}

	static Direction facing(DynamicBlockEntity blockEntity, DynamicContentDefinition definition) {
		return definition.block() != null && definition.block().directional()
				? blockEntity.getBlockState().getValue(DynamicCarrierBlock.FACING) : Direction.NORTH;
	}

	public static @Nullable Storage<FluidVariant> fluid(DynamicBlockEntity blockEntity, @Nullable Direction side) {
		DynamicContentDefinition definition = definition(blockEntity);
		DynamicTransportSpec spec = definition == null ? null : definition.transport();
		if (spec == null || spec.tank() == null) return null;
		Storage<FluidVariant> tank = blockEntity.transport().tank();
		if (side == null) return tank;
		DynamicTransportPort port = spec.port(DynamicTransportMedium.FLUID, side, facing(blockEntity, definition));
		if (port == null) return null;
		return switch (port.mode()) {
			case IN -> FilteringStorage.insertOnlyOf(tank);
			case OUT -> FilteringStorage.extractOnlyOf(tank);
			case BOTH -> tank;
		};
	}

	/**
	 * Applies item ports to the block's existing inventory storage. Without item ports the inventory keeps its own
	 * rules on every face; belts accept items dropped onto them.
	 */
	public static @Nullable Storage<ItemVariant> items(DynamicBlockEntity blockEntity, @Nullable Direction side,
			@Nullable Storage<ItemVariant> inventory) {
		DynamicContentDefinition definition = definition(blockEntity);
		DynamicTransportSpec spec = definition == null ? null : definition.transport();
		if (spec == null) return inventory;
		if (spec.conduit() != null && spec.conduit().kind() == DynamicConduitKind.BELT) {
			return ConveyorBelts.storage(blockEntity);
		}
		if (inventory == null || side == null || !spec.hasItemPorts()) return inventory;
		DynamicTransportPort port = spec.port(DynamicTransportMedium.ITEM, side, facing(blockEntity, definition));
		if (port == null) return null;
		return switch (port.mode()) {
			case IN -> FilteringStorage.insertOnlyOf(inventory);
			case OUT -> FilteringStorage.extractOnlyOf(inventory);
			case BOTH -> inventory;
		};
	}
}
