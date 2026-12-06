package com.yeyito.littlechemistry.crafting.display;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The items lying in one crafting grid (a crafting table, or a workstation's input grid at its root block), by slot.
 * No items clears the grid. Sent on a change, when a player is sent the chunk, and when the block is broken.
 */
public record TableItemsPayload(BlockPos pos, List<Slot> items) implements CustomPacketPayload {
	public static final int MAX_ITEMS = 54;
	public static final Type<TableItemsPayload> TYPE = new Type<>(LittleChemistry.id("table_items"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TableItemsPayload> CODEC =
			CustomPacketPayload.codec(TableItemsPayload::write, TableItemsPayload::read);

	public record Slot(int slot, ItemStack stack) {
	}

	public TableItemsPayload {
		pos = pos.immutable();
		items = List.copyOf(items);
		if (items.size() > MAX_ITEMS) throw new IllegalArgumentException("Too many grid items: " + items.size());
	}

	private static TableItemsPayload read(RegistryFriendlyByteBuf buffer) {
		BlockPos pos = buffer.readBlockPos();
		int count = buffer.readVarInt();
		if (count < 0 || count > MAX_ITEMS) throw new IllegalArgumentException("Too many grid items: " + count);
		List<Slot> items = new ArrayList<>(count);
		for (int index = 0; index < count; index++) {
			int slot = buffer.readVarInt();
			items.add(new Slot(slot, ItemStack.STREAM_CODEC.decode(buffer)));
		}
		return new TableItemsPayload(pos, items);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeBlockPos(pos);
		buffer.writeVarInt(items.size());
		for (Slot item : items) {
			buffer.writeVarInt(item.slot());
			ItemStack.STREAM_CODEC.encode(buffer, item.stack());
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
