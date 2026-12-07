package com.yeyito.littlechemistry.gameplay.mixin;

import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeBookPage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RecipeBookComponent.class)
public interface RecipeBookComponentAccessor {
	@Accessor("recipeBookPage")
	RecipeBookPage littleChemistry$recipeBookPage();

	@Accessor("searchBox")
	net.minecraft.client.gui.components.EditBox littleChemistry$searchBox();
}
