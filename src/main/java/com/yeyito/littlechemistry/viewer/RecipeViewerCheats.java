package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Server side of recipe viewer cheat mode. */
public final class RecipeViewerCheats {
	private RecipeViewerCheats() {
	}

	/** Creative players and game-master operators may cheat items in, as with the creative inventory or /give. */
	public static boolean mayCheat(Player player) {
		return player.hasInfiniteMaterials() || player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	/**
	 * Returns the stack the server will actually give, or empty when the request is refused. Generated content is
	 * rebuilt from the catalog so only existing definitions can be given; ordinary items keep their components
	 * (potions, enchanted books) but may not pose as generated content.
	 */
	public static ItemStack validated(ItemStack requested) {
		if (requested == null || requested.isEmpty() || requested.is(Items.AIR)) return ItemStack.EMPTY;
		int count = Math.max(1, Math.min(requested.getCount(), requested.getMaxStackSize()));
		Identifier content = DynamicContentObjects.CONTENT_ID == null ? null : requested.get(DynamicContentObjects.CONTENT_ID);
		if (DynamicContentObjects.isCarrierItem(requested.getItem())) {
			DynamicContentDefinition definition = content == null ? null : DynamicContentCatalog.find(content);
			if (definition == null) return ItemStack.EMPTY;
			ItemStack stack = DynamicContentObjects.createStack(definition);
			stack.setCount(Math.max(1, Math.min(count, stack.getMaxStackSize())));
			return stack;
		}
		if (content != null) return ItemStack.EMPTY;
		return requested.copyWithCount(count);
	}

	public static void give(ServerPlayer player, ItemStack requested) {
		if (!mayCheat(player)) return;
		ItemStack stack = validated(requested);
		if (stack.isEmpty()) return;
		LittleChemistry.LOGGER.debug("Recipe viewer gave {} × {} to {}", stack.getCount(), stack.getItem(), player.getName().getString());
		if (!player.getInventory().add(stack) && !stack.isEmpty()) player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		player.containerMenu.broadcastChanges();
	}
}
