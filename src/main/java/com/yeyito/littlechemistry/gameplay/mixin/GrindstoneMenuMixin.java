package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GrindstoneMenu.class)
public abstract class GrindstoneMenuMixin extends AbstractContainerMenu implements StationMenuAccess {
	@Shadow @Final private Container resultSlots;
	@Shadow @Final private Container repairSlots;
	@Unique private StationMenuState littleChemistry$state;
	@Unique private boolean littleChemistry$aiResult;
	@Unique private boolean littleChemistry$vanillaResult;

	protected GrindstoneMenuMixin(MenuType<?> type, int containerId) {
		super(type, containerId);
	}

	@Shadow
	private void createResult() {
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V", at = @At("TAIL"))
	private void littleChemistry$initialize(int containerId, Inventory inventory, ContainerLevelAccess access,
			CallbackInfo callback) {
		littleChemistry$state = new StationMenuState(this, inventory.player.level());
		this.addDataSlot(littleChemistry$state);
		StationMenuState.openInputs(this, 0, 1);
		StationMenuState.wrapResult(this, 2, 0, 1);
	}

	@Inject(method = "createResult", at = @At("RETURN"))
	private void littleChemistry$createAiResult(CallbackInfo callback) {
		ItemStack top = this.repairSlots.getItem(0);
		ItemStack bottom = this.repairSlots.getItem(1);
		// The grindstone grinds modifiers off too: one modified item alone gives it back plain.
		ItemStack ground = this.resultSlots.getItem(0);
		if (!ground.isEmpty()) {
			com.yeyito.littlechemistry.modifier.Modifiers.clear(ground, null);
		} else if (top.isEmpty() != bottom.isEmpty()) {
			ItemStack single = top.isEmpty() ? bottom : top;
			if (single.getCount() == 1 && !com.yeyito.littlechemistry.modifier.Modifiers.data(single).isEmpty()) {
				ItemStack plain = single.copy();
				com.yeyito.littlechemistry.modifier.Modifiers.clear(plain, null);
				this.resultSlots.setItem(0, plain);
			}
		}
		// Different generated items share one carrier item, so vanilla would merge one into the other.
		if (!top.isEmpty() && !bottom.isEmpty() && top.is(bottom.getItem())
				&& !java.util.Objects.equals(top.get(DynamicContentObjects.CONTENT_ID),
						bottom.get(DynamicContentObjects.CONTENT_ID))) {
			this.resultSlots.setItem(0, ItemStack.EMPTY);
		}
		littleChemistry$aiResult = false;
		littleChemistry$vanillaResult = !this.resultSlots.getItem(0).isEmpty();
		if (littleChemistry$vanillaResult || littleChemistry$state == null) return;
		ItemStack result = littleChemistry$state.find();
		if (result.isEmpty()) return;
		littleChemistry$aiResult = true;
		this.resultSlots.setItem(0, result);
		StationMenuState.resendResult(this, 2);
		this.broadcastChanges();
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return VanillaStation.GRINDSTONE;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.repairSlots.getItem(0), this.repairSlots.getItem(1));
	}

	@Override
	public boolean littleChemistry$vanillaHandles() {
		return littleChemistry$vanillaResult;
	}

	@Override
	public boolean littleChemistry$showsAiResult() {
		return littleChemistry$aiResult;
	}

	@Override
	public void littleChemistry$refreshStation() {
		this.createResult();
	}
}
