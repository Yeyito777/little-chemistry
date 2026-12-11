package com.yeyito.littlechemistry.item;

import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import com.yeyito.littlechemistry.crafting.PortableCraftingComponents;
import com.yeyito.littlechemistry.crafting.PortableCraftingState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Retired: the Crafting Table on a Stick no longer exists in play (a table you carry on a stick makes no sense). The
 * item stays registered only so old worlds load; any stack a player holds turns into a plain crafting table and gives
 * back the ingredients left in its grid. A stick still inventing a recipe waits until that job ends, so nothing is
 * lost or duplicated.
 */
public final class CraftingTableOnAStickItem extends Item {
	public CraftingTableOnAStickItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer) retire(serverPlayer, player.getItemInHand(hand));
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (context.getPlayer() instanceof ServerPlayer serverPlayer) retire(serverPlayer, context.getItemInHand());
		return InteractionResult.SUCCESS;
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
		if (!(entity instanceof ServerPlayer player)) return;
		if (stack.get(PortableCraftingComponents.STATE) == PortableCraftingState.GENERATING) {
			// Let a running job finish first; reconciling clears the state once it has.
			AiCraftingManager manager = AiCraftingManager.active();
			if (manager != null && manager.belongsTo(level)) manager.reconcilePortableStack(stack, level);
			if (stack.get(PortableCraftingComponents.STATE) == PortableCraftingState.GENERATING) return;
		}
		retire(player, stack);
	}

	/** Replaces {@code carrier} in the player's inventory with a crafting table and returns its grid contents. */
	static void retire(ServerPlayer player, ItemStack carrier) {
		if (carrier.isEmpty() || carrier.get(PortableCraftingComponents.STATE) == PortableCraftingState.GENERATING) {
			return;
		}
		Inventory inventory = player.getInventory();
		int index = -1;
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (inventory.getItem(slot) == carrier) {
				index = slot;
				break;
			}
		}
		if (index < 0) return;
		List<ItemStack> grid = carrier.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
				.nonEmptyItemCopyStream().toList();
		inventory.setItem(index, new ItemStack(Items.CRAFTING_TABLE, carrier.getCount()));
		for (ItemStack stack : grid) inventory.placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		player.sendSystemMessage(Component.literal("[Little Chemistry] The Crafting Table on a Stick is retired: "
				+ "it became a crafting table" + (grid.isEmpty() ? "." : " and gave back its grid.")));
	}
}
