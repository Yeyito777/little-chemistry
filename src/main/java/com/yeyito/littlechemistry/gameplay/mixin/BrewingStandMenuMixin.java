package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BrewingStandMenu.class)
public abstract class BrewingStandMenuMixin extends AbstractContainerMenu implements StationMenuAccess {
	@Shadow @Final private Container brewingStand;
	@Unique private StationMenuState littleChemistry$state;
	@Unique private Level littleChemistry$level;

	protected BrewingStandMenuMixin(MenuType<?> type, int containerId) {
		super(type, containerId);
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/Container;Lnet/minecraft/world/inventory/ContainerData;)V",
			at = @At("TAIL"))
	private void littleChemistry$initialize(int containerId, Inventory inventory, Container container, ContainerData data,
			CallbackInfo callback) {
		littleChemistry$level = inventory.player.level();
		littleChemistry$state = new StationMenuState(this, littleChemistry$level);
		this.addDataSlot(littleChemistry$state);
		StationMenuState.openInputs(this, 0, 1, 2, 3);
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return VanillaStation.BREWING;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.brewingStand.getItem(3), littleChemistry$base());
	}

	/** The first bottle slot the reagent does not brew yet. */
	@Unique
	private ItemStack littleChemistry$base() {
		ItemStack reagent = this.brewingStand.getItem(3);
		if (reagent.isEmpty() || !(littleChemistry$level instanceof ServerLevel level)) return ItemStack.EMPTY;
		for (int slot = 0; slot < 3; slot++) {
			ItemStack base = this.brewingStand.getItem(slot);
			if (!base.isEmpty() && level.recipeAccess().getRecipeFor(RecipeType.BREWING,
					new BrewingInput(base, reagent), level).isEmpty()) return base;
		}
		return ItemStack.EMPTY;
	}

	@Override
	public boolean littleChemistry$vanillaHandles() {
		return false;
	}

	@Override
	public void littleChemistry$refreshStation() {
	}
}
