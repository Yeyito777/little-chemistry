package com.yeyito.littlechemistry.client.viewer;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlot;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;
import com.yeyito.littlechemistry.viewer.ViewerKeys;
import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** JEI-style recipe browser: one tab per category, paged recipes, and drill-down history. */
public final class RecipeViewerScreen extends Screen {
	public enum Mode {
		RECIPES,
		USES
	}

	private static final Identifier PAGE_BACKWARD = Identifier.withDefaultNamespace("recipe_book/page_backward");
	private static final Identifier PAGE_BACKWARD_HIGHLIGHTED =
			Identifier.withDefaultNamespace("recipe_book/page_backward_highlighted");
	private static final Identifier PAGE_FORWARD = Identifier.withDefaultNamespace("recipe_book/page_forward");
	private static final Identifier PAGE_FORWARD_HIGHLIGHTED =
			Identifier.withDefaultNamespace("recipe_book/page_forward_highlighted");
	private static final int TEXT = 0xFF404040;
	private static final int TAB_SIZE = 24;
	private static final int SPACING = 8;
	private static final int HEADER = 46;
	private static final int MIN_WIDTH = 176;
	private static final int TRANSFER_SIZE = 10;
	private static final Identifier BUTTON = Identifier.withDefaultNamespace("widget/button");
	private static final Identifier BUTTON_HIGHLIGHTED = Identifier.withDefaultNamespace("widget/button_highlighted");

	private final Screen parent;
	private final Deque<View> history = new ArrayDeque<>();
	private ItemStack focus;
	private Mode mode;
	private List<Tab> tabs;
	private int tab;
	private int page;
	private long indexRevision;

	private int panelX;
	private int panelY;
	private int panelWidth;
	private int panelHeight;
	private int firstTab;
	private int visibleTabs;
	private final List<Hit> hits = new ArrayList<>();
	private int cycle;
	/** Where the recipe being drawn put each input: {input index, x, y}, for the transfer button's missing marks. */
	private final List<int[]> drawnInputs = new ArrayList<>();
	private ViewerSnapshot.Recipe drawing;

	private RecipeViewerScreen(Screen parent, ItemStack focus, Mode mode, List<Tab> tabs) {
		super(Component.translatable("screen.little_chemistry.recipes"));
		this.parent = parent;
		this.focus = focus.copyWithCount(1);
		this.mode = mode;
		this.tabs = tabs;
		this.indexRevision = ClientRecipeIndex.get().revision();
	}

	/** Opens (or navigates the open) recipe screen; does nothing when the stack has no recipes or uses. */
	public static boolean show(ItemStack stack, Mode mode) {
		return show(stack, mode, false);
	}

	/** As {@link #show(ItemStack, Mode)}, optionally starting on the first recipe tab rather than the information tab. */
	public static boolean show(ItemStack stack, Mode mode, boolean recipeFirst) {
		if (stack == null || stack.isEmpty()) return false;
		Minecraft minecraft = Minecraft.getInstance();
		Screen current = minecraft.gui.screen();
		if (current instanceof RecipeViewerScreen screen) return screen.navigate(stack, mode);
		List<Tab> tabs = tabsFor(stack, mode);
		if (tabs.isEmpty()) return false;
		IngredientListOverlay.INSTANCE.focusLost();
		RecipeViewerScreen screen = new RecipeViewerScreen(current, stack, mode, tabs);
		if (recipeFirst && tabs.size() > 1 && tabs.getFirst().info() != null) screen.tab = 1;
		minecraft.gui.setScreen(screen);
		return true;
	}

	private static List<Tab> tabsFor(ItemStack stack, Mode mode) {
		ClientRecipeIndex index = ClientRecipeIndex.get();
		List<Tab> tabs = new ArrayList<>();
		String content = ViewerKeys.contentName(stack);
		DynamicContentDefinition definition = content == null ? null : DynamicContentCatalog.find(content);
		if (definition != null) tabs.add(new Tab(null, definition));
		List<ClientRecipeIndex.Group> groups = mode == Mode.RECIPES ? index.recipesFor(stack) : index.usesOf(stack);
		for (ClientRecipeIndex.Group group : groups) tabs.add(new Tab(group, null));
		if (definition != null && groups.isEmpty() && mode == Mode.USES) return List.of();
		return tabs;
	}

	private boolean navigate(ItemStack stack, Mode newMode) {
		List<Tab> newTabs = tabsFor(stack, newMode);
		if (newTabs.isEmpty()) return false;
		history.push(new View(focus, mode, tab, page));
		apply(stack, newMode, newTabs, 0, 0);
		return true;
	}

	private void apply(ItemStack stack, Mode newMode, List<Tab> newTabs, int newTab, int newPage) {
		focus = stack.copyWithCount(1);
		mode = newMode;
		tabs = newTabs;
		tab = Math.max(0, Math.min(newTab, tabs.size() - 1));
		page = newPage;
		indexRevision = ClientRecipeIndex.get().revision();
		layout();
	}

	private boolean back() {
		while (!history.isEmpty()) {
			View view = history.pop();
			List<Tab> previous = tabsFor(view.focus(), view.mode());
			if (previous.isEmpty()) continue;
			apply(view.focus(), view.mode(), previous, view.tab(), view.page());
			return true;
		}
		return false;
	}

	@Override
	protected void init() {
		layout();
	}

	private void layout() {
		int needed = MIN_WIDTH;
		for (Tab candidate : tabs) {
			if (candidate.group() == null) continue;
			for (ViewerSnapshot.Recipe recipe : candidate.group().recipes()) {
				needed = Math.max(needed, size(candidate.group().category(), recipe)[0] + 16);
			}
		}
		// Room on the right of each recipe for the transfer button when opened from a station.
		if (parent instanceof AbstractContainerScreen<?>) needed += 2 * (TRANSFER_SIZE + 4);
		panelWidth = Math.min(needed, Math.max(MIN_WIDTH, width - 60));
		int maxHeight = Math.max(120, Math.min(height - 34, 256));
		panelX = Math.max(26, (width - panelWidth) / 2 - Math.max(0, (width - panelWidth) / 2 - 26) / 4);
		panelY = Math.max(24, (height - maxHeight) / 2 + 10);
		panelHeight = maxHeight;
		panelHeight = Math.min(maxHeight, Math.max(120, contentHeight()));
		visibleTabs = Math.max(1, (panelWidth - 4) / (TAB_SIZE + 2));
		int overlayLeft = panelX + panelWidth;
		IngredientListOverlay.INSTANCE.layout(width, height, overlayLeft);
		clampPage();
	}

	/** Height the current tab needs, so short tabs get a short panel anchored at the same top edge. */
	private int contentHeight() {
		Tab current = current();
		if (current.group() == null) return Integer.MAX_VALUE;
		int perPage = perPage();
		int shown = Math.min(perPage, current.group().recipes().size());
		int tallest = 18;
		for (ViewerSnapshot.Recipe recipe : current.group().recipes()) {
			tallest = Math.max(tallest, size(current.group().category(), recipe)[1]);
		}
		return HEADER + shown * (tallest + SPACING) + 4;
	}

	private void clampPage() {
		page = Math.max(0, Math.min(page, pageCount() - 1));
		if (tab < firstTab) firstTab = tab;
		if (tab >= firstTab + visibleTabs) firstTab = tab - visibleTabs + 1;
		firstTab = Math.max(0, Math.min(firstTab, Math.max(0, tabs.size() - visibleTabs)));
	}

	private Tab current() {
		return tabs.get(tab);
	}

	private int perPage() {
		Tab current = current();
		if (current.group() == null) return 1;
		int tallest = 18;
		for (ViewerSnapshot.Recipe recipe : current.group().recipes()) {
			tallest = Math.max(tallest, size(current.group().category(), recipe)[1]);
		}
		int available = panelHeight - HEADER - 6;
		return Math.max(1, (available + SPACING) / (tallest + SPACING));
	}

	private int pageCount() {
		Tab current = current();
		if (current.group() == null) return 1;
		return Math.max(1, (current.group().recipes().size() + perPage() - 1) / perPage());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (ClientRecipeIndex.get().revision() != indexRevision) refreshAfterSync();
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		hits.clear();
		drawTabs(graphics, mouseX, mouseY);
		ViewerRendering.panel(graphics, panelX, panelY, panelWidth, panelHeight);
		Tab current = current();
		String title = current.group() == null ? "Information" : current.group().category().title();
		drawNavigationRow(graphics, panelY + 5, title, mouseX, mouseY, tabs.size() > 1);
		drawNavigationRow(graphics, panelY + 24, (page + 1) + "/" + pageCount(), mouseX, mouseY, pageCount() > 1);
		graphics.fill(panelX + 6, panelY + HEADER - 4, panelX + panelWidth - 6, panelY + HEADER - 3, 0xFF8B8B8B);

		if (current.group() == null) {
			drawInformation(graphics, current.info(), panelX + 8, panelY + HEADER, panelWidth - 16);
		} else {
			drawCatalysts(graphics, current.group().category());
			int perPage = perPage();
			List<ViewerSnapshot.Recipe> recipes = current.group().recipes();
			int y = panelY + HEADER;
			for (int index = page * perPage; index < Math.min(recipes.size(), (page + 1) * perPage); index++) {
				ViewerSnapshot.Recipe recipe = recipes.get(index);
				int[] size = size(current.group().category(), recipe);
				int x = panelX + (panelWidth - size[0]) / 2;
				drawnInputs.clear();
				drawing = recipe;
				drawRecipe(graphics, current.group().category(), recipe, x, y);
				drawing = null;
				drawTransfer(graphics, current.group().category(), recipe, index, x + size[0] + 4,
						y + size[1] - TRANSFER_SIZE, mouseX, mouseY);
				y += size[1] + SPACING;
			}
		}

		IngredientListOverlay overlay = IngredientListOverlay.INSTANCE;
		Hit hovered = hitAt(mouseX, mouseY);
		overlay.render(graphics, mouseX, mouseY, partialTick, hovered == null);
		if (hovered != null) {
			if (hovered.stack().isEmpty()) {
				if (!hovered.extra().isEmpty()) {
					graphics.setComponentTooltipForNextFrame(font, hovered.extra(), mouseX, mouseY);
				}
			} else {
				graphics.fill(hovered.x(), hovered.y(), hovered.x() + 16, hovered.y() + 16, 0x80FFFFFF);
				ViewerRendering.stackTooltip(graphics, hovered.stack(), hovered.extra(), mouseX, mouseY);
			}
		}
	}

	private void refreshAfterSync() {
		List<Tab> refreshed = tabsFor(focus, mode);
		indexRevision = ClientRecipeIndex.get().revision();
		if (refreshed.isEmpty()) return;
		String selected = tabId(current());
		tabs = refreshed;
		tab = 0;
		for (int index = 0; index < tabs.size(); index++) {
			if (tabId(tabs.get(index)).equals(selected)) tab = index;
		}
		layout();
	}

	private static String tabId(Tab tab) {
		return tab.group() == null ? "info" : tab.group().category().id();
	}

	private void drawTabs(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		for (int slot = 0; slot < visibleTabs && firstTab + slot < tabs.size(); slot++) {
			int index = firstTab + slot;
			Tab candidate = tabs.get(index);
			int x = panelX + 2 + slot * (TAB_SIZE + 2);
			int y = panelY - TAB_SIZE + 2;
			boolean selected = index == tab;
			if (selected) {
				ViewerRendering.panel(graphics, x, y, TAB_SIZE, TAB_SIZE + 2);
			} else {
				ViewerRendering.panel(graphics, x, y + 2, TAB_SIZE, TAB_SIZE - 2);
				graphics.fill(x + 3, y + 5, x + TAB_SIZE - 3, y + TAB_SIZE - 1, 0xFF9C9C9C);
			}
			ItemStack icon = candidate.group() == null ? new ItemStack(Items.BOOK) : candidate.group().category().icon();
			graphics.item(icon, x + 4, y + (selected ? 4 : 5));
			List<Component> lines = new ArrayList<>();
			if (candidate.group() == null) {
				lines.add(Component.literal("Information"));
			} else {
				lines.add(Component.literal(candidate.group().category().title()));
				int count = candidate.group().recipes().size();
				lines.add(Component.literal(count + (count == 1 ? " recipe" : " recipes")).withStyle(ChatFormatting.GRAY));
			}
			hits.add(new Hit(x, y, TAB_SIZE, TAB_SIZE, ItemStack.EMPTY, lines, Action.TAB, index));
		}
	}

	private void drawNavigationRow(GuiGraphicsExtractor graphics, int y, String text, int mouseX, int mouseY,
			boolean arrows) {
		int left = panelX + 6;
		int right = panelX + panelWidth - 18;
		if (arrows) {
			boolean leftHover = inside(mouseX, mouseY, left, y, 12, 17);
			boolean rightHover = inside(mouseX, mouseY, right, y, 12, 17);
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, leftHover ? PAGE_BACKWARD_HIGHLIGHTED : PAGE_BACKWARD,
					left, y, 12, 17);
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, rightHover ? PAGE_FORWARD_HIGHLIGHTED : PAGE_FORWARD,
					right, y, 12, 17);
			boolean category = y == panelY + 5;
			hits.add(new Hit(left, y, 12, 17, ItemStack.EMPTY, List.of(),
					category ? Action.PREVIOUS_TAB : Action.PREVIOUS_PAGE, 0));
			hits.add(new Hit(right, y, 12, 17, ItemStack.EMPTY, List.of(),
					category ? Action.NEXT_TAB : Action.NEXT_PAGE, 0));
		}
		String clipped = font.plainSubstrByWidth(text, panelWidth - 44);
		graphics.text(font, clipped, panelX + (panelWidth - font.width(clipped)) / 2, y + 5, TEXT, false);
	}

	private void drawCatalysts(GuiGraphicsExtractor graphics, ViewerSnapshot.Category category) {
		List<ItemStack> catalysts = category.catalysts();
		if (catalysts.isEmpty()) return;
		int fit = Math.max(1, (panelHeight - 10) / 18);
		int count = Math.min(fit, catalysts.size());
		int x = panelX - 24;
		int y = panelY + 2;
		ViewerRendering.panel(graphics, x, y, 26, count * 18 + 8);
		for (int index = 0; index < count; index++) {
			int slotY = y + 4 + index * 18;
			ViewerRendering.slotBackground(graphics, x + 4, slotY);
			graphics.item(catalysts.get(index), x + 5, slotY + 1);
			hits.add(new Hit(x + 5, slotY + 1, 16, 16, catalysts.get(index), List.of(), Action.STACK, 0));
		}
	}

	/** Width and height of one recipe block. */
	private int[] size(ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe) {
		return switch (category.layout()) {
			case CRAFTING -> new int[]{116, 54};
			case COOKING -> new int[]{116, 36};
			case SINGLE -> new int[]{82, 18};
			case SMITHING -> new int[]{108, 18};
			case FUEL -> new int[]{150, 18};
			case BREWING -> new int[]{110, 54};
			case ANVIL -> new int[]{116, 30};
			case GRINDSTONE -> new int[]{86, 40};
			case WORKSTATION -> {
				WorkstationLayout layout = WorkstationLayout.of(category, recipe);
				yield layout == null ? genericSize(recipe) : new int[]{layout.width(), layout.height() + 12};
			}
		};
	}

	/** Slots, arrow and result; wide enough for the process line under them ("Made with a Glassblower's Pipe"). */
	private int[] genericSize(ViewerSnapshot.Recipe recipe) {
		int columns = Math.min(5, Math.max(1, recipe.inputs().size()));
		int rows = Math.max(1, (recipe.inputs().size() + 4) / 5);
		return new int[]{Math.max(columns * 18 + 54, font.width(processLabel(recipe))), Math.max(18, rows * 18) + 12};
	}

	private void drawRecipe(GuiGraphicsExtractor graphics, ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe,
			int x, int y) {
		cycle = ViewerRendering.cycleIndex(recipe, focus);
		switch (category.layout()) {
			case CRAFTING -> {
				int width = recipe.shapeless() ? shapelessWidth(recipe) : Math.max(1, recipe.width());
				for (int row = 0; row < 3; row++) {
					for (int column = 0; column < 3; column++) {
						int slotX = x + column * 18;
						int slotY = y + row * 18;
						ViewerRendering.slotBackground(graphics, slotX, slotY);
						int index = recipe.shapeless() ? row * width + column : row * recipe.width() + column;
						boolean inShape = recipe.shapeless() ? column < width && index < recipe.inputs().size()
								: column < recipe.width() && row < recipe.height();
						if (inShape && index < recipe.inputs().size()) {
							drawSlot(graphics, recipe.inputs().get(index), slotX + 1, slotY + 1, false);
						}
					}
				}
				ViewerRendering.arrow(graphics, x + 61, y + 19);
				if (recipe.shapeless()) {
					hits.add(new Hit(x + 61, y + 19, 24, 16, ItemStack.EMPTY,
							List.of(Component.literal("Shapeless")), Action.NONE, 0));
				}
				ViewerRendering.slotBackground(graphics, x + 94, y + 18);
				drawOutputs(graphics, recipe, x + 95, y + 19);
			}
			case COOKING -> {
				ViewerRendering.slotBackground(graphics, x, y);
				if (!recipe.inputs().isEmpty()) drawSlot(graphics, recipe.inputs().getFirst(), x + 1, y + 1, false);
				ViewerRendering.flame(graphics, x + 2, y + 20);
				ViewerRendering.arrow(graphics, x + 24, y + 1);
				ViewerRendering.slotBackground(graphics, x + 56, y);
				drawOutputs(graphics, recipe, x + 57, y + 1);
				String time = seconds(recipe.duration()) + "s";
				graphics.text(font, time, x + 24, y + 22, TEXT, false);
				if (recipe.experience() > 0) {
					String experience = trim(recipe.experience()) + " XP";
					graphics.text(font, experience, x + 116 - font.width(experience), y + 22, TEXT, false);
				}
			}
			case SINGLE -> {
				ViewerRendering.slotBackground(graphics, x, y);
				if (!recipe.inputs().isEmpty()) drawSlot(graphics, recipe.inputs().getFirst(), x + 1, y + 1, false);
				ViewerRendering.arrow(graphics, x + 26, y + 1);
				ViewerRendering.slotBackground(graphics, x + 64, y);
				drawOutputs(graphics, recipe, x + 65, y + 1);
			}
			case SMITHING -> {
				for (int index = 0; index < 3; index++) {
					ViewerRendering.slotBackground(graphics, x + index * 18, y);
					if (index < recipe.inputs().size()) {
						drawSlot(graphics, recipe.inputs().get(index), x + index * 18 + 1, y + 1, false);
					}
				}
				ViewerRendering.arrow(graphics, x + 59, y + 1);
				ViewerRendering.slotBackground(graphics, x + 90, y);
				drawOutputs(graphics, recipe, x + 91, y + 1);
			}
			case FUEL -> {
				ViewerRendering.slotBackground(graphics, x, y);
				if (!recipe.inputs().isEmpty()) drawSlot(graphics, recipe.inputs().getFirst(), x + 1, y + 1, false);
				ViewerRendering.flame(graphics, x + 22, y + 2);
				String text;
				if (recipe.process().equals(com.yeyito.littlechemistry.viewer.StationRecipeExport.BREWING_FUEL_PROCESS)) {
					text = "Brews " + recipe.duration();
				} else {
					text = recipe.duration() > 0
							? seconds(recipe.duration()) + "s, smelts " + trim(recipe.duration() / 200.0F)
							: "Fuel";
				}
				graphics.text(font, text, x + 40, y + 5, TEXT, false);
			}
			case WORKSTATION -> drawWorkstation(graphics, category, recipe, x, y);
			case BREWING -> {
				// [reagent, base, fuel?] like the brewing stand: fuel at the left, reagent above the bottle.
				if (recipe.inputs().size() > 2) {
					ViewerRendering.slotBackground(graphics, x, y);
					drawSlot(graphics, recipe.inputs().get(2), x + 1, y + 1, false);
				}
				ViewerRendering.slotBackground(graphics, x + 34, y);
				if (!recipe.inputs().isEmpty()) drawSlot(graphics, recipe.inputs().get(0), x + 35, y + 1, false);
				graphics.fill(x + 42, y + 20, x + 44, y + 34, 0xFF8B8B8B);
				ViewerRendering.slotBackground(graphics, x + 34, y + 36);
				if (recipe.inputs().size() > 1) drawSlot(graphics, recipe.inputs().get(1), x + 35, y + 37, false);
				ViewerRendering.arrow(graphics, x + 56, y + 37);
				ViewerRendering.slotBackground(graphics, x + 88, y + 36);
				drawOutputs(graphics, recipe, x + 89, y + 37);
			}
			case ANVIL -> {
				ViewerRendering.slotBackground(graphics, x, y);
				if (!recipe.inputs().isEmpty()) drawSlot(graphics, recipe.inputs().get(0), x + 1, y + 1, false);
				graphics.text(font, "+", x + 23, y + 5, TEXT, false);
				ViewerRendering.slotBackground(graphics, x + 32, y);
				if (recipe.inputs().size() > 1) drawSlot(graphics, recipe.inputs().get(1), x + 33, y + 1, false);
				ViewerRendering.arrow(graphics, x + 58, y + 1);
				ViewerRendering.slotBackground(graphics, x + 92, y);
				drawOutputs(graphics, recipe, x + 93, y + 1);
				if (recipe.duration() > 0) {
					Component cost = Component.translatable("container.repair.cost", recipe.duration());
					graphics.text(font, cost, x + 116 - font.width(cost), y + 21, 0xFF3D8C1E, false);
				}
			}
			case GRINDSTONE -> {
				ViewerRendering.slotBackground(graphics, x, y);
				if (!recipe.inputs().isEmpty()) drawSlot(graphics, recipe.inputs().get(0), x + 1, y + 1, false);
				ViewerRendering.slotBackground(graphics, x, y + 22);
				if (recipe.inputs().size() > 1) drawSlot(graphics, recipe.inputs().get(1), x + 1, y + 23, false);
				ViewerRendering.arrow(graphics, x + 28, y + 12);
				ViewerRendering.slotBackground(graphics, x + 62, y + 11);
				drawOutputs(graphics, recipe, x + 63, y + 12);
			}
		}
	}

	/** JEI's "+" button: shown only for recipes that go into the station the viewer was opened from. */
	private void drawTransfer(GuiGraphicsExtractor graphics, ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe,
			int index, int x, int y, int mouseX, int mouseY) {
		RecipeTransferClient.State state = RecipeTransferClient.state(parent, category, recipe);
		if (state == null) return;
		boolean hovered = inside(mouseX, mouseY, x, y, TRANSFER_SIZE, TRANSFER_SIZE);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hovered && state.ready() ? BUTTON_HIGHLIGHTED : BUTTON,
				x, y, TRANSFER_SIZE, TRANSFER_SIZE);
		if (!state.ready()) graphics.fill(x + 1, y + 1, x + TRANSFER_SIZE - 1, y + TRANSFER_SIZE - 1, 0x80FF2020);
		graphics.text(font, "+", x + (TRANSFER_SIZE - font.width("+")) / 2 + 1, y + 1, 0xFFFFFFFF, true);
		if (hovered) {
			for (int[] input : drawnInputs) {
				if (state.missing().contains(input[0])) {
					graphics.fill(input[1], input[2], input[1] + 16, input[2] + 16, 0x80FF0000);
				}
			}
		}
		hits.add(new Hit(x, y, TRANSFER_SIZE, TRANSFER_SIZE, ItemStack.EMPTY, state.tooltip(), Action.TRANSFER, index));
	}

	private void transfer(Hit hit, boolean max) {
		Tab current = current();
		if (current.group() == null || hit.value() >= current.group().recipes().size()) return;
		ViewerSnapshot.Recipe recipe = current.group().recipes().get(hit.value());
		RecipeTransferClient.State state = RecipeTransferClient.state(parent, current.group().category(), recipe);
		if (state == null || !state.ready()) return;
		RecipeTransferClient.transfer(parent, recipe, max);
		onClose();
	}

	private static int shapelessWidth(ViewerSnapshot.Recipe recipe) {
		int count = recipe.inputs().size();
		return count <= 1 ? 1 : count <= 4 ? 2 : 3;
	}

	private void drawWorkstation(GuiGraphicsExtractor graphics, ViewerSnapshot.Category category,
			ViewerSnapshot.Recipe recipe, int x, int y) {
		WorkstationLayout layout = WorkstationLayout.of(category, recipe);
		if (layout == null) {
			int[] size = genericSize(recipe);
			for (int index = 0; index < recipe.inputs().size(); index++) {
				int slotX = x + (index % 5) * 18;
				int slotY = y + (index / 5) * 18;
				ViewerRendering.slotBackground(graphics, slotX, slotY);
				drawSlot(graphics, recipe.inputs().get(index), slotX + 1, slotY + 1, true);
			}
			int columns = Math.min(5, Math.max(1, recipe.inputs().size()));
			int middle = y + (size[1] - 12 - 18) / 2;
			ViewerRendering.arrow(graphics, x + columns * 18 + 6, middle + 1);
			ViewerRendering.slotBackground(graphics, x + columns * 18 + 36, middle);
			drawOutputs(graphics, recipe, x + columns * 18 + 37, middle + 1);
			drawProcess(graphics, recipe, x, y + size[1] - 10);
			return;
		}
		graphics.fill(x - 2, y - 2, x + layout.width() + 2, y + layout.height() + 2, layout.background());
		for (WorkstationLayout.Placed placed : layout.slots()) {
			ViewerRendering.slotBackground(graphics, x + placed.x(), y + placed.y());
			ViewerSnapshot.Slot slot = slotFor(recipe, placed.slot().id());
			if (slot != null) {
				drawSlot(graphics, slot, x + placed.x() + 1, y + placed.y() + 1, true, placed.slot());
			} else if (placed.slot().tooltip() != null) {
				hits.add(new Hit(x + placed.x() + 1, y + placed.y() + 1, 16, 16, ItemStack.EMPTY,
						List.of(Component.literal(placed.slot().tooltip())), Action.NONE, 0));
			}
		}
		drawProcess(graphics, recipe, x, y + layout.height() + 3);
	}

	private void drawProcess(GuiGraphicsExtractor graphics, ViewerSnapshot.Recipe recipe, int x, int y) {
		if (recipe.process().isEmpty()) return;
		graphics.text(font, processLabel(recipe), x, y, 0xFF606060, false);
	}

	private static String processLabel(ViewerSnapshot.Recipe recipe) {
		if (recipe.process().isEmpty()) return "";
		String label = recipe.process().replace('_', ' ');
		return label.substring(0, 1).toUpperCase(Locale.ROOT) + label.substring(1);
	}

	private static ViewerSnapshot.Slot slotFor(ViewerSnapshot.Recipe recipe, String slotId) {
		for (ViewerSnapshot.Slot slot : recipe.inputs()) if (slot.slotId().equals(slotId)) return slot;
		for (ViewerSnapshot.Slot slot : recipe.outputs()) if (slot.slotId().equals(slotId)) return slot;
		return null;
	}

	private void drawOutputs(GuiGraphicsExtractor graphics, ViewerSnapshot.Recipe recipe, int x, int y) {
		if (recipe.outputs().isEmpty()) return;
		drawSlot(graphics, recipe.outputs().getFirst(), x, y, false);
	}

	private void drawSlot(GuiGraphicsExtractor graphics, ViewerSnapshot.Slot slot, int x, int y, boolean showCount) {
		drawSlot(graphics, slot, x, y, showCount, null);
	}

	private void drawSlot(GuiGraphicsExtractor graphics, ViewerSnapshot.Slot slot, int x, int y, boolean showCount,
			DynamicWorkstationSlot workstationSlot) {
		ItemStack stack = ViewerRendering.shown(slot, cycle, focus);
		if (stack.isEmpty()) return;
		recordInput(slot, x, y);
		com.yeyito.littlechemistry.client.ui.LootTint.slot(graphics, x, y, stack);
		graphics.item(stack, x, y);
		graphics.itemDecorations(font, stack, x, y);
		int marker = ViewerRendering.useColor(slot.use());
		if (marker != 0) {
			graphics.fill(x - 1, y - 1, x + 3, y + 3, 0xFF000000);
			graphics.fill(x - 1, y - 1, x + 2, y + 2, marker);
		}
		List<Component> extra = new ArrayList<>(ViewerRendering.useLines(slot));
		if (workstationSlot != null && workstationSlot.tooltip() != null) {
			extra.add(Component.literal(workstationSlot.tooltip()).withStyle(ChatFormatting.DARK_AQUA));
		}
		hits.add(new Hit(x, y, 16, 16, stack, extra, Action.STACK, 0));
	}

	/** Matches a drawn slot to its recipe input by identity, each input once, so repeated ingredients stay apart. */
	private void recordInput(ViewerSnapshot.Slot slot, int x, int y) {
		if (drawing == null) return;
		for (int input = 0; input < drawing.inputs().size(); input++) {
			if (drawing.inputs().get(input) != slot) continue;
			boolean taken = false;
			for (int[] drawn : drawnInputs) if (drawn[0] == input) taken = true;
			if (taken) continue;
			drawnInputs.add(new int[]{input, x, y});
			return;
		}
	}

	private void drawInformation(GuiGraphicsExtractor graphics, DynamicContentDefinition definition, int x, int y,
			int width) {
		ItemStack stack = DynamicContentObjects.createStack(definition);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(2.0F, 2.0F);
		graphics.item(stack, 0, 0);
		graphics.pose().popMatrix();
		hits.add(new Hit(x, y, 32, 32, stack, List.of(), Action.STACK, 0));
		int textX = x + 38;
		Component name = stack.getHoverName().copy().withStyle(definition.rarityTier().nameStyle());
		List<FormattedCharSequence> nameLines = font.split(name, width - 42);
		graphics.fill(textX - 3, y - 1, x + width, y + 3 + (nameLines.size() + 1) * 10, 0xFF2B2B2B);
		int line = y + 2;
		for (FormattedCharSequence part : nameLines) {
			graphics.text(font, part, textX, line, 0xFFFFFFFF, true);
			line += 10;
		}
		String rarity = capitalize(definition.rarityTier().serializedName());
		graphics.text(font, Component.literal(rarity).withStyle(definition.rarityTier().nameStyle()), textX, line, 0xFFFFFFFF, true);
		graphics.text(font, kind(definition), textX + font.width(rarity) + 6, line, 0xFFA0A0A0, true);
		line = Math.max(line + 14, y + 38);
		int bottom = panelY + panelHeight - 8;
		if (!definition.description().isBlank()) {
			for (FormattedCharSequence part : font.split(Component.literal(definition.description()), width)) {
				if (line + 9 > bottom) return;
				graphics.text(font, part, x, line, TEXT, false);
				line += 10;
			}
			line += 6;
		}
		ClientRecipeIndex index = ClientRecipeIndex.get();
		Set<String> madeBy = new LinkedHashSet<>();
		for (ClientRecipeIndex.Group group : index.recipesFor(stack)) madeBy.add(group.category().title());
		if (!madeBy.isEmpty() && line + 9 <= bottom) {
			graphics.text(font, "Invented in", x, line, 0xFF202020, false);
			line += 11;
			for (String source : madeBy) {
				if (line + 9 > bottom) return;
				graphics.text(font, "  " + source, x, line, 0xFF2B5797, false);
				line += 10;
			}
			line += 6;
		}
		int uses = 0;
		for (ClientRecipeIndex.Group group : index.usesOf(stack)) uses += group.recipes().size();
		if (uses > 0 && line + 9 <= bottom) {
			graphics.text(font, "Used in " + uses + (uses == 1 ? " recipe" : " recipes"), x, line, TEXT, false);
		}
	}

	private static String kind(DynamicContentDefinition definition) {
		if (definition.workstation() != null) return "Workstation";
		return capitalize(definition.type().serializedName());
	}

	private static String capitalize(String value) {
		return value.isEmpty() ? value : value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
	}

	private static String seconds(int ticks) {
		return trim(ticks / 20.0F);
	}

	private static String trim(float value) {
		if (value == Math.rint(value)) return Integer.toString((int) value);
		return String.format(Locale.ROOT, "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	private Hit hitAt(double mouseX, double mouseY) {
		for (int index = hits.size() - 1; index >= 0; index--) {
			Hit hit = hits.get(index);
			if (inside(mouseX, mouseY, hit.x(), hit.y(), hit.width(), hit.height())) {
				return hit.stack().isEmpty() && hit.extra().isEmpty() && hit.action() != Action.TAB ? null : hit;
			}
		}
		return null;
	}

	private Hit actionAt(double mouseX, double mouseY) {
		for (int index = hits.size() - 1; index >= 0; index--) {
			Hit hit = hits.get(index);
			if (inside(mouseX, mouseY, hit.x(), hit.y(), hit.width(), hit.height())) return hit;
		}
		return null;
	}

	private ItemStack hoveredStack(double mouseX, double mouseY) {
		Hit hit = actionAt(mouseX, mouseY);
		if (hit != null && !hit.stack().isEmpty()) return hit.stack();
		if (hit != null && hit.action() == Action.TAB && tabs.get(hit.value()).group() != null) {
			return tabs.get(hit.value()).group().category().icon();
		}
		return IngredientListOverlay.INSTANCE.stackAt(mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (IngredientListOverlay.INSTANCE.mouseClicked(event, doubleClick)) return true;
		Hit hit = actionAt(event.x(), event.y());
		if (hit == null) return super.mouseClicked(event, doubleClick);
		switch (hit.action()) {
			case TAB -> {
				if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
					Tab clicked = tabs.get(hit.value());
					if (clicked.group() != null) show(clicked.group().category().icon(), Mode.USES);
				} else {
					selectTab(hit.value());
				}
			}
			case PREVIOUS_TAB -> selectTab(Math.floorMod(tab - 1, tabs.size()));
			case NEXT_TAB -> selectTab(Math.floorMod(tab + 1, tabs.size()));
			case PREVIOUS_PAGE -> page = Math.floorMod(page - 1, pageCount());
			case NEXT_PAGE -> page = Math.floorMod(page + 1, pageCount());
			case STACK -> RecipeViewerClient.clickStack(hit.stack(), event.button());
			case TRANSFER -> {
				if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) transfer(hit, event.hasShiftDown());
			}
			case NONE -> {
			}
		}
		return true;
	}

	private void selectTab(int index) {
		tab = index;
		page = 0;
		layout();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (IngredientListOverlay.INSTANCE.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		if (scrollY != 0 && inside(mouseX, mouseY, panelX, panelY - TAB_SIZE, panelWidth, panelHeight + TAB_SIZE)) {
			page = Math.floorMod(page + (scrollY > 0 ? -1 : 1), pageCount());
			return true;
		}
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (IngredientListOverlay.INSTANCE.keyPressed(event)) return true;
		if (RecipeViewerClient.isToggleOverlay(event)) {
			IngredientListOverlay.INSTANCE.toggleHidden();
			return true;
		}
		if (event.isEscape()) {
			onClose();
			return true;
		}
		if (RecipeViewerClient.BACK.matches(event)) {
			if (!back()) onClose();
			return true;
		}
		Minecraft minecraft = Minecraft.getInstance();
		double mouseX = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
		double mouseY = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
		if (RecipeViewerClient.SHOW_RECIPES.matches(event)) {
			show(hoveredStack(mouseX, mouseY), Mode.RECIPES);
			return true;
		}
		if (RecipeViewerClient.SHOW_USES.matches(event)) {
			show(hoveredStack(mouseX, mouseY), Mode.USES);
			return true;
		}
		if (minecraft.options.keyInventory.matches(event)) {
			closeEverything();
			return true;
		}
		if (event.isLeft()) {
			page = Math.floorMod(page - 1, pageCount());
			return true;
		}
		if (event.isRight()) {
			page = Math.floorMod(page + 1, pageCount());
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (IngredientListOverlay.INSTANCE.charTyped(event)) return true;
		return super.charTyped(event);
	}

	@Override
	public void onClose() {
		IngredientListOverlay.INSTANCE.focusLost();
		minecraft.gui.setScreen(parent);
	}

	private void closeEverything() {
		IngredientListOverlay.INSTANCE.focusLost();
		if (parent instanceof AbstractContainerScreen<?> && minecraft.player != null) {
			minecraft.player.closeContainer();
		} else {
			minecraft.gui.setScreen(null);
		}
	}

	@Override
	public void removed() {
		IngredientListOverlay.INSTANCE.focusLost();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}

	private static boolean inside(double x, double y, int left, int top, int width, int height) {
		return x >= left && y >= top && x < left + width && y < top + height;
	}

	private record View(ItemStack focus, Mode mode, int tab, int page) {
	}

	private record Tab(ClientRecipeIndex.Group group, DynamicContentDefinition info) {
	}

	private enum Action {
		NONE,
		STACK,
		TAB,
		PREVIOUS_TAB,
		NEXT_TAB,
		PREVIOUS_PAGE,
		NEXT_PAGE,
		TRANSFER
	}

	private record Hit(int x, int y, int width, int height, ItemStack stack, List<Component> extra, Action action,
			int value) {
	}

	/** A generated workstation's own slot positions, cropped to the slots its recipes use. */
	record WorkstationLayout(int width, int height, int background, List<Placed> slots) {
		private static final int MAX_WIDTH = 240;
		private static final int MAX_HEIGHT = 128;

		record Placed(DynamicWorkstationSlot slot, int x, int y) {
		}

		static WorkstationLayout of(ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe) {
			if (category.workstation().isEmpty()) return null;
			DynamicContentDefinition definition = DynamicContentCatalog.find(category.workstation());
			if (definition == null || definition.workstation() == null) return null;
			DynamicWorkstationSpec spec = definition.workstation();
			Set<String> used = new LinkedHashSet<>();
			recipe.inputs().forEach(slot -> used.add(slot.slotId()));
			recipe.outputs().forEach(slot -> used.add(slot.slotId()));
			List<DynamicWorkstationSlot> shown = new ArrayList<>();
			for (DynamicWorkstationSlot slot : spec.slots()) {
				if (used.contains(slot.id()) || slot.role().capturesRecipeInput()
						|| slot.role() == com.yeyito.littlechemistry.content.DynamicWorkstationSlotRole.OUTPUT) {
					shown.add(slot);
				}
			}
			for (String id : used) {
				if (spec.slot(id) == null) return null;
			}
			if (shown.isEmpty()) return null;
			int minX = Integer.MAX_VALUE;
			int minY = Integer.MAX_VALUE;
			int maxX = Integer.MIN_VALUE;
			int maxY = Integer.MIN_VALUE;
			for (DynamicWorkstationSlot slot : shown) {
				minX = Math.min(minX, slot.x() - 1);
				minY = Math.min(minY, slot.y() - 1);
				maxX = Math.max(maxX, slot.x() + 17);
				maxY = Math.max(maxY, slot.y() + 17);
			}
			int width = maxX - minX;
			int height = maxY - minY;
			if (width > MAX_WIDTH || height > MAX_HEIGHT) return null;
			List<Placed> placed = new ArrayList<>(shown.size());
			for (DynamicWorkstationSlot slot : shown) placed.add(new Placed(slot, slot.x() - 1 - minX, slot.y() - 1 - minY));
			return new WorkstationLayout(width, height, argb(spec.ui().backgroundColor()), placed);
		}

		private static int argb(String rgba) {
			long value = Long.parseUnsignedLong(rgba, 16);
			return (int) (value & 0xFFL) << 24 | (int) (value >>> 8);
		}
	}
}
