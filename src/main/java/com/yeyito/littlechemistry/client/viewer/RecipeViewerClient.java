package com.yeyito.littlechemistry.client.viewer;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.gameplay.mixin.AbstractContainerScreenAccessor;
import com.yeyito.littlechemistry.network.RecipeViewerPayload;
import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import com.yeyito.littlechemistry.viewer.ViewerSnapshotCodec;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Client wiring for the recipe viewer: key mappings, snapshot sync, and the container-screen overlay. */
public final class RecipeViewerClient {
	static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(LittleChemistry.id("recipe_viewer"));
	public static final KeyMapping SHOW_RECIPES = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.little_chemistry.show_recipes", com.yeyito.littlechemistry.client.LittleChemistryKeys.SHOW_RECIPES, CATEGORY));
	public static final KeyMapping SHOW_USES = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.little_chemistry.show_uses", com.yeyito.littlechemistry.client.LittleChemistryKeys.SHOW_USES, CATEGORY));
	public static final KeyMapping BACK = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.little_chemistry.recipe_back", com.yeyito.littlechemistry.client.LittleChemistryKeys.RECIPE_BACK, CATEGORY));
	public static final KeyMapping TOGGLE_OVERLAY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.little_chemistry.toggle_ingredients", com.yeyito.littlechemistry.client.LittleChemistryKeys.TOGGLE_INGREDIENTS, CATEGORY));
	private static long receivedRevision = Long.MIN_VALUE;
	/** Bumped on disconnect so a snapshot decoded for the previous server is dropped. */
	private static long connection;
	private static final java.util.concurrent.ExecutorService DECODER =
			java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
				Thread thread = new Thread(runnable, "Little Chemistry recipe viewer");
				thread.setDaemon(true);
				return thread;
			});

	private RecipeViewerClient() {
	}

	public static void initialize() {
		// Decoding the stacks and indexing thousands of recipes happens on a worker; the render thread only swaps it in.
		ClientPlayNetworking.registerGlobalReceiver(RecipeViewerPayload.TYPE, (payload, context) -> {
			Minecraft client = context.client();
			if (payload.revision() <= receivedRevision) return;
			var registries = client.getConnection() != null ? client.getConnection().registryAccess()
					: client.level.registryAccess();
			long epoch = connection;
			DECODER.execute(() -> {
				try {
					long started = System.nanoTime();
					ViewerSnapshot snapshot = ViewerSnapshotCodec.decode(payload.snapshot(), registries);
					ClientRecipeIndex index = new ClientRecipeIndex(snapshot);
					long millis = (System.nanoTime() - started) / 1_000_000;
					client.execute(() -> {
						if (epoch != connection || payload.revision() <= receivedRevision) return;
						receivedRevision = payload.revision();
						ClientRecipeIndex.install(index);
						LittleChemistry.LOGGER.info("Recipe viewer received {} recipes in {} categories (revision {}, "
								+ "decoded in {} ms off the render thread)", snapshot.recipes().size(),
								snapshot.categories().size(), snapshot.revision(), millis);
					});
				} catch (Exception error) {
					LittleChemistry.LOGGER.error("Could not read the recipe viewer snapshot", error);
				}
			});
		});
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			connection++;
			receivedRevision = Long.MIN_VALUE;
			ClientRecipeIndex.clear();
			IngredientList.invalidate();
		});
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof AbstractContainerScreen<?> container) || !showsOverlay(container)) return;
			layoutFor(container);
			ScreenMouseEvents.allowMouseClick(screen).register((current, event) -> {
				IngredientListOverlay overlay = IngredientListOverlay.INSTANCE;
				return !overlay.mouseClicked(event, false);
			});
			ScreenMouseEvents.allowMouseScroll(screen).register((current, mouseX, mouseY, scrollX, scrollY) ->
					!IngredientListOverlay.INSTANCE.mouseScrolled(mouseX, mouseY, scrollY));
			ScreenKeyboardEvents.allowKeyPress(screen).register((current, event) -> !keyPressed(container, event));
			ScreenKeyboardEvents.allowCharType(screen).register((current, event) ->
					!IngredientListOverlay.INSTANCE.charTyped(event));
			ScreenEvents.remove(screen).register(removed -> IngredientListOverlay.INSTANCE.focusLost());
		});
	}

	/** Creative players and game-master operators see the cheat toggle; the server checks again on every give. */
	public static boolean cheatAllowed() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player != null && com.yeyito.littlechemistry.viewer.RecipeViewerCheats.mayCheat(minecraft.player)
				&& ClientPlayNetworking.canSend(com.yeyito.littlechemistry.network.RecipeViewerGivePayload.TYPE);
	}

	/**
	 * JEI click semantics for any ingredient: in cheat mode left click gives a full stack and right click one item;
	 * otherwise left click shows recipes and right click shows uses.
	 */
	public static void clickStack(ItemStack stack, int button) {
		if (stack.isEmpty()) return;
		boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
		boolean right = button == InputConstants.MOUSE_BUTTON_RIGHT;
		if (!left && !right) return;
		if (IngredientListOverlay.INSTANCE.cheating()) {
			int count = left ? stack.getMaxStackSize() : 1;
			ClientPlayNetworking.send(new com.yeyito.littlechemistry.network.RecipeViewerGivePayload(stack.copyWithCount(count)));
			return;
		}
		RecipeViewerScreen.show(stack, left ? RecipeViewerScreen.Mode.RECIPES : RecipeViewerScreen.Mode.USES);
	}

	public static boolean isToggleOverlay(KeyEvent event) {
		return TOGGLE_OVERLAY.matches(event) && event.hasControlDown();
	}

	private static void layoutFor(AbstractContainerScreen<?> screen) {
		AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) screen;
		int guiRight = accessor.littleChemistry$leftPos() + accessor.littleChemistry$imageWidth();
		int guiLeft = accessor.littleChemistry$leftPos();
		for (AbstractWidget widget : Screens.getWidgets(screen)) {
			if (widget.getX() >= guiLeft + accessor.littleChemistry$imageWidth() - 4) {
				guiRight = Math.max(guiRight, widget.getRight());
			}
		}
		IngredientListOverlay.INSTANCE.layout(screen.width, screen.height, guiRight);
	}

	/**
	 * Whether a container screen gets the ingredient list. Generated GUIs (dials, readouts, books with buttons) get it
	 * only when they have item slots: host slots or the player's inventory, where looking up recipes helps.
	 */
	public static boolean showsOverlay(AbstractContainerScreen<?> screen) {
		return !(screen instanceof com.yeyito.littlechemistry.client.screen.DynamicScreenScreen)
				|| !screen.getMenu().slots.isEmpty();
	}

	/** Draws the overlay between the container contents and the carried stack. */
	public static void renderContainerOverlay(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics,
			int mouseX, int mouseY, float partialTick) {
		if (!showsOverlay(screen)) return;
		layoutIfMoved(screen);
		boolean carrying = !screen.getMenu().getCarried().isEmpty();
		IngredientListOverlay.INSTANCE.render(graphics, mouseX, mouseY, partialTick, !carrying);
	}

	private static int lastLeft = Integer.MIN_VALUE;
	private static Screen lastScreen;

	private static void layoutIfMoved(AbstractContainerScreen<?> screen) {
		int left = ((AbstractContainerScreenAccessor) screen).littleChemistry$leftPos();
		if (left != lastLeft || screen != lastScreen) {
			lastLeft = left;
			lastScreen = screen;
			layoutFor(screen);
		}
	}

	private static boolean keyPressed(AbstractContainerScreen<?> screen, KeyEvent event) {
		IngredientListOverlay overlay = IngredientListOverlay.INSTANCE;
		if (overlay.keyPressed(event)) return true;
		if (isToggleOverlay(event)) {
			overlay.toggleHidden();
			return true;
		}
		if (otherTextFieldFocused(screen)) return false;
		boolean recipes = SHOW_RECIPES.matches(event);
		boolean uses = SHOW_USES.matches(event);
		if (!recipes && !uses) return false;
		ItemStack stack = hoveredStack(screen);
		if (stack.isEmpty()) return false;
		RecipeViewerScreen.show(stack, recipes ? RecipeViewerScreen.Mode.RECIPES : RecipeViewerScreen.Mode.USES);
		return true;
	}

	private static ItemStack hoveredStack(AbstractContainerScreen<?> screen) {
		Minecraft minecraft = Minecraft.getInstance();
		double mouseX = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
		double mouseY = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
		ItemStack overlay = IngredientListOverlay.INSTANCE.stackAt(mouseX, mouseY);
		if (!overlay.isEmpty()) return overlay;
		Slot slot = ((AbstractContainerScreenAccessor) screen).littleChemistry$hoveredSlot();
		if (slot != null && slot.hasItem()) return slot.getItem();
		if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen<?> book) {
			var component = ((com.yeyito.littlechemistry.gameplay.mixin.AbstractRecipeBookScreenAccessor) book)
					.littleChemistry$recipeBookComponent();
			if (component != null && component.isVisible()) {
				var page = ((com.yeyito.littlechemistry.gameplay.mixin.RecipeBookComponentAccessor) component).littleChemistry$recipeBookPage();
				var button = page == null ? null : ((com.yeyito.littlechemistry.gameplay.mixin.RecipeBookPageAccessor) page)
						.littleChemistry$hoveredButton();
				if (button != null) return button.getDisplayStack();
			}
		}
		return ItemStack.EMPTY;
	}

	private static boolean otherTextFieldFocused(Screen screen) {
		if (screen.getFocused() instanceof EditBox box && box.canConsumeInput()) return true;
		if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen<?> book) {
			var component = ((com.yeyito.littlechemistry.gameplay.mixin.AbstractRecipeBookScreenAccessor) book)
					.littleChemistry$recipeBookComponent();
			if (component != null && component.isVisible()) {
				EditBox search = ((com.yeyito.littlechemistry.gameplay.mixin.RecipeBookComponentAccessor) component).littleChemistry$searchBox();
				if (search != null && search.canConsumeInput()) return true;
			}
		}
		for (AbstractWidget widget : Screens.getWidgets(screen)) {
			if (widget instanceof EditBox box && box.canConsumeInput()) return true;
		}
		return false;
	}
}
