package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.StationApply;
import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnchantmentMenu.class)
public abstract class EnchantmentMenuMixin extends AbstractContainerMenu implements StationMenuAccess {
	@Shadow @Final private Container enchantSlots;
	@Shadow @Final private ContainerLevelAccess access;
	@Unique private StationMenuState littleChemistry$state;

	protected EnchantmentMenuMixin(MenuType<?> type, int containerId) {
		super(type, containerId);
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V", at = @At("TAIL"))
	private void littleChemistry$initialize(int containerId, Inventory inventory, ContainerLevelAccess access,
			CallbackInfo callback) {
		littleChemistry$state = new StationMenuState(this, inventory.player.level());
		this.addDataSlot(littleChemistry$state);
		StationMenuState.openInputs(this, 1);
	}

	@Inject(method = "clickMenuButton", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$makeRecipe(Player player, int buttonId, CallbackInfoReturnable<Boolean> result) {
		if (buttonId == MAKE_RECIPE_BUTTON_ID && player instanceof ServerPlayer serverPlayer) {
			result.setReturnValue(littleChemistry$requestRecipe(serverPlayer));
			return;
		}
		// The catalyst slot takes anything now, but only lapis pays for vanilla enchanting.
		ItemStack catalyst = this.enchantSlots.getItem(1);
		if (!catalyst.isEmpty() && !catalyst.is(Items.LAPIS_LAZULI)) result.setReturnValue(false);
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return VanillaStation.ENCHANTING;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.enchantSlots.getItem(0), this.enchantSlots.getItem(1));
	}

	@Override
	public boolean littleChemistry$vanillaHandles() {
		ItemStack item = this.enchantSlots.getItem(0);
		ItemStack catalyst = this.enchantSlots.getItem(1);
		if (item.isEmpty()) return true;
		return item.isEnchantable() && (catalyst.isEmpty() || catalyst.is(Items.LAPIS_LAZULI));
	}

	@Override
	public boolean littleChemistry$requestRecipe(ServerPlayer player) {
		ItemStack result = littleChemistry$vanillaHandles() ? ItemStack.EMPTY : littleChemistry$state.find();
		if (result.isEmpty()) return StationMenuAccess.super.littleChemistry$requestRecipe(player);
		if (!StationApply.payLevel(player)) return false;
		ItemStack catalyst = StationApply.spend(player, this.enchantSlots.getItem(1));
		this.enchantSlots.setItem(1, catalyst);
		this.enchantSlots.setItem(0, result);
		this.enchantSlots.setChanged();
		this.access.execute((level, pos) -> level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE,
				SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F));
		this.broadcastChanges();
		return true;
	}

	@Override
	public void littleChemistry$refreshStation() {
		this.slotsChanged(this.enchantSlots);
	}
}
