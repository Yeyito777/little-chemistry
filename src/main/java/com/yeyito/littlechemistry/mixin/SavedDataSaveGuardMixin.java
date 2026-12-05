package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.resources.RegistryOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Map;

/**
 * Generated content can leave a piece of world data in a state its codec rejects. Vanilla then throws out of the whole
 * save, which crashes the server and leaves every other piece unsaved. That one piece is skipped instead (it keeps its
 * last good copy on disk and is retried at the next save) and the error is logged.
 */
@Mixin(SavedDataStorage.class)
abstract class SavedDataSaveGuardMixin {
	@WrapMethod(method = "lambda$collectDirtyTagsToSave$1")
	private void littleChemistry$skipUnsavable(Map<?, ?> tags, SavedDataType<?> type, RegistryOps<Tag> ops, SavedData data,
			Operation<Void> original) {
		try {
			original.call(tags, type, ops, data);
		} catch (RuntimeException unsavable) {
			LittleChemistry.LOGGER.error("Could not save world data {}; kept its previous copy on disk", type.id(), unsavable);
		}
	}
}
