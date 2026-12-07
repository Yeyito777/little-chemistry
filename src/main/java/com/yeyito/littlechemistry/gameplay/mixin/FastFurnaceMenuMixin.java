package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.BlastFurnaceMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.RecipeBookType;
import net.minecraft.world.inventory.SmokerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipePropertySet;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({BlastFurnaceMenu.class, SmokerMenu.class})
public abstract class FastFurnaceMenuMixin extends AbstractFurnaceMenu implements StationMenuAccess {
	@Unique private StationMenuState littleChemistry$state;

	protected FastFurnaceMenuMixin(MenuType<?> menuType, ResourceKey<RecipePropertySet> acceptedInputs,
			RecipeBookType recipeBookType, int containerId, Inventory inventory, Container container, ContainerData data) {
		super(menuType, acceptedInputs, recipeBookType, containerId, inventory, container, data);
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;)V", at = @At("TAIL"))
	private void littleChemistry$initializeClient(int containerId, Inventory inventory, CallbackInfo callback) {
		littleChemistry$initialize();
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/Container;Lnet/minecraft/world/inventory/ContainerData;)V",
			at = @At("TAIL"))
	private void littleChemistry$initializeServer(int containerId, Inventory inventory, Container container,
			ContainerData data, CallbackInfo callback) {
		littleChemistry$initialize();
	}

	@Unique
	private void littleChemistry$initialize() {
		littleChemistry$state = new StationMenuState(this, this.level);
		this.addDataSlot(littleChemistry$state);
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return (Object)this instanceof SmokerMenu ? VanillaStation.SMOKING : VanillaStation.BLASTING;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.slots.getFirst().getItem());
	}

	@Override
	public boolean littleChemistry$vanillaHandles() {
		ItemStack ingredient = this.slots.getFirst().getItem();
		if (ingredient.isEmpty() || !(this.level instanceof ServerLevel serverLevel)) return true;
		RecipeType<? extends AbstractCookingRecipe> type =
				littleChemistry$station() == VanillaStation.SMOKING ? RecipeType.SMOKING : RecipeType.BLASTING;
		return serverLevel.recipeAccess().getRecipeFor(type, new SingleRecipeInput(ingredient), serverLevel).isPresent();
	}

	@Override
	protected boolean canSmelt(ItemStack stack) {
		return super.canSmelt(stack) || littleChemistry$state.recipes() != null
				&& !littleChemistry$state.recipes().find(littleChemistry$station(), List.of(stack)).isEmpty();
	}

	@Override
	public void littleChemistry$refreshStation() {
	}
}
