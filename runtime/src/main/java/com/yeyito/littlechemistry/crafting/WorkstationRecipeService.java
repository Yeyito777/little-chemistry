package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.function.Supplier;

/**
 * A host's recipe system as the runtime sees it: the AI recipes of generated workstations and the alternates preview
 * of recipe jobs. Little Chemistry's crafting manager provides it. Without a provider, generated workstations still
 * run their behavior; only inventing a recipe on demand ("Make Recipe") is unavailable.
 */
public interface WorkstationRecipeService {
	boolean isWorkstationLocked(ServerLevel level, BlockPos pos);

	boolean isWorkstationSlotLocked(ServerLevel level, BlockPos pos, int slotIndex);

	Set<Integer> workstationLockedSlotIndexes(ServerLevel level, BlockPos pos);

	/** Changes whenever the cached workstation recipes change. */
	int workstationRecipeStamp();

	@Nullable AiWorkstationRecipe findWorkstationRecipe(WorkstationRecipeSignature signature);

	/** Starts inventing a recipe for the workstation's current inputs; false when nothing started. */
	boolean requestWorkstationRecipe(ServerPlayer player, DynamicBlockEntity workstation);

	/** How many of a recipe job's alternates would be cached (shown to the model by {@code verify}). */
	JsonObject previewAlternates(JsonObject context, RecipeAlternates alternates, String output);

	/** Sets where the active service comes from (the host's manager of the running server). */
	static void provide(Supplier<? extends @Nullable WorkstationRecipeService> provider) {
		Holder.provider = provider;
	}

	/** The running server's service, or null. */
	static @Nullable WorkstationRecipeService active() {
		Supplier<? extends @Nullable WorkstationRecipeService> provider = Holder.provider;
		return provider == null ? null : provider.get();
	}

	final class Holder {
		private static volatile @Nullable Supplier<? extends @Nullable WorkstationRecipeService> provider;

		private Holder() {
		}
	}
}
