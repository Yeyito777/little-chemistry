package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPattern;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LoomMenu.class)
public abstract class LoomMenuMixin extends AbstractContainerMenu implements StationMenuAccess {
	@Shadow @Final private DataSlot selectedBannerPatternIndex;
	@Shadow private List<Holder<BannerPattern>> selectablePatterns;
	@Shadow @Final private Slot bannerSlot;
	@Shadow @Final private Slot dyeSlot;
	@Shadow @Final private Slot patternSlot;
	@Shadow @Final private Slot resultSlot;
	@Shadow @Final private Container inputContainer;
	@Unique private StationMenuState littleChemistry$state;
	@Unique private boolean littleChemistry$aiResult;

	protected LoomMenuMixin(MenuType<?> type, int containerId) {
		super(type, containerId);
	}

	@Shadow
	private static boolean isDyeItem(ItemStack stack) {
		return false;
	}

	@Shadow
	private static boolean isPatternItem(ItemStack stack) {
		return false;
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V", at = @At("TAIL"))
	private void littleChemistry$initialize(int containerId, Inventory inventory, ContainerLevelAccess access,
			CallbackInfo callback) {
		littleChemistry$state = new StationMenuState(this, inventory.player.level());
		this.addDataSlot(littleChemistry$state);
		StationMenuState.openInputs(this, 0, 1, 2);
		StationMenuState.wrapResult(this, 3, 0, 1, 2);
	}

	/** Vanilla assumes banner, dye, and pattern items, so other inputs never reach its pattern logic. */
	@Inject(method = "slotsChanged", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$weaveOtherInputs(Container changed, CallbackInfo callback) {
		littleChemistry$aiResult = false;
		if (littleChemistry$vanillaHandles()) return;
		this.selectablePatterns = List.of();
		this.selectedBannerPatternIndex.set(-1);
		ItemStack result = littleChemistry$state == null ? ItemStack.EMPTY : littleChemistry$state.find();
		littleChemistry$aiResult = !result.isEmpty();
		this.resultSlot.set(result);
		if (littleChemistry$aiResult) StationMenuState.resendResult(this, 3);
		this.broadcastChanges();
		callback.cancel();
	}

	@Inject(method = "clickMenuButton", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$makeRecipe(Player player, int buttonId, CallbackInfoReturnable<Boolean> result) {
		if (buttonId == MAKE_RECIPE_BUTTON_ID && player instanceof ServerPlayer serverPlayer) {
			result.setReturnValue(littleChemistry$requestRecipe(serverPlayer));
		}
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return VanillaStation.LOOM;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.bannerSlot.getItem(), this.dyeSlot.getItem(), this.patternSlot.getItem());
	}

	/** A banner with a dye, or nothing at all, is vanilla's own work. */
	@Override
	public boolean littleChemistry$vanillaHandles() {
		ItemStack banner = this.bannerSlot.getItem();
		ItemStack dye = this.dyeSlot.getItem();
		ItemStack pattern = this.patternSlot.getItem();
		if (banner.isEmpty() && dye.isEmpty() && pattern.isEmpty()) return true;
		return banner.getItem() instanceof BannerItem && isDyeItem(dye) && (pattern.isEmpty() || isPatternItem(pattern));
	}

	@Override
	public boolean littleChemistry$showsAiResult() {
		return littleChemistry$aiResult;
	}

	@Override
	public void littleChemistry$refreshStation() {
		this.slotsChanged(this.inputContainer);
	}
}
