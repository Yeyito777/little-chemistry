package com.yeyito.littlechemistry.gameplay.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
	@Accessor("leftPos")
	int littleChemistry$leftPos();

	@Accessor("topPos")
	int littleChemistry$topPos();

	@Accessor("imageWidth")
	int littleChemistry$imageWidth();

	@Accessor("imageHeight")
	int littleChemistry$imageHeight();

	@Accessor("hoveredSlot")
	Slot littleChemistry$hoveredSlot();

	@Accessor("isQuickCrafting")
	void littleChemistry$setQuickCrafting(boolean quickCrafting);

	@Accessor("quickCraftSlots")
	java.util.Set<Slot> littleChemistry$quickCraftSlots();
}
