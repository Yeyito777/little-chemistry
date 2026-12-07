package com.yeyito.littlechemistry.mixin;


import com.yeyito.littlechemistry.crafting.ItemIdentity;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The server refuses renames (see AnvilGeneratedItemsMixin); the name field only accepts typing for name tags. */
@Mixin(AnvilScreen.class)
public abstract class AnvilScreenMixin {
	@Shadow private EditBox name;

	@Inject(method = "slotChanged", at = @At("TAIL"))
	private void littleChemistry$lockNameField(AbstractContainerMenu container, int slotIndex, ItemStack itemStack,
			CallbackInfo callback) {
		if (slotIndex == 0 && name != null) name.setEditable(ItemIdentity.anvilNameEditable(itemStack));
	}
}
