package com.yeyito.littlechemistry.client.viewer;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicRarity;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The tree of everything invented in this world, drawn like the advancements screen: a framed dark window,
 * one advancement frame per invention, lines from ingredients to products. Drag to pan, scroll to zoom,
 * hover to see a node's recipe and light up its neighbours, click to open its recipes.
 */
public final class ChemistryTreeScreen extends Screen {
	public static final Component TITLE = Component.translatable("screen.little_chemistry.chemistry_tree");
	private static final Identifier WINDOW = Identifier.withDefaultNamespace("textures/gui/advancements/window.png");
	private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("textures/block/deepslate_tiles.png");
	private static final Identifier[] FRAMES = {
			Identifier.withDefaultNamespace("advancements/task_frame_obtained"),
			Identifier.withDefaultNamespace("advancements/goal_frame_obtained"),
			Identifier.withDefaultNamespace("advancements/challenge_frame_obtained")};
	private static final Identifier[] DIM_FRAMES = {
			Identifier.withDefaultNamespace("advancements/task_frame_unobtained"),
			Identifier.withDefaultNamespace("advancements/goal_frame_unobtained"),
			Identifier.withDefaultNamespace("advancements/challenge_frame_unobtained")};
	private static final int NODE = ChemistryTreeLayout.NODE;
	private static final int PADDING = 16;
	private static final float MIN_ZOOM = 0.2F;
	private static final float MAX_ZOOM = 2.0F;
	private static final float ICON_ZOOM = 0.3F;
	private static final int EDGE = 0x55FFFFFF;
	private static final int EDGE_SECONDARY = 0x28FFFFFF;
	private static final int EDGE_FADED = 0x14FFFFFF;
	private static final int EDGE_INGREDIENT = 0xFF6EE06E;
	private static final int EDGE_PRODUCT = 0xFFFFC23D;

	private static Graph cached;
	/** The last view, so reopening (or returning from the recipe viewer) lands where the player left off. */
	private static float savedZoom = -1;
	private static double savedX;
	private static double savedY;
	/** The recipe screen this tree last opened, so its tree button returns here instead of stacking. */
	private static @Nullable Screen openedViewer;
	private static @Nullable ChemistryTreeScreen openedFrom;

	private final @Nullable Screen parent;
	private Graph graph;
	private int windowX;
	private int windowY;
	private int windowWidth;
	private int windowHeight;
	private int insideX;
	private int insideY;
	private int insideWidth;
	private int insideHeight;
	private float zoom = -1;
	private double offsetX;
	private double offsetY;
	private boolean dragging;
	private double dragDistance;
	private int hovered = -1;

	public ChemistryTreeScreen(@Nullable Screen parent) {
		super(TITLE);
		this.parent = parent;
	}

	/** Opens the tree over the current screen, or returns to the tree a recipe screen was opened from. */
	public static void open() {
		Minecraft minecraft = Minecraft.getInstance();
		Screen current = minecraft.gui.screen();
		if (current != null && current == openedViewer && openedFrom != null) {
			minecraft.gui.setScreen(openedFrom);
			return;
		}
		minecraft.gui.setScreen(new ChemistryTreeScreen(current));
	}

	/**
	 * The graph, its layout and per-node frame and rarity colour, rebuilt only when the recipe snapshot or the
	 * content catalog changes.
	 */
	private record Graph(Object snapshot, Object catalog, ChemistryTree tree, ChemistryTreeLayout layout, int[] frames,
			int[] colors) {
	}

	private static Graph graph() {
		ClientRecipeIndex index = ClientRecipeIndex.get();
		List<DynamicContentDefinition> definitions = DynamicContentCatalog.definitions();
		Graph current = cached;
		if (current != null && current.snapshot() == index.snapshot() && current.catalog() == definitions) return current;
		Map<String, DynamicContentDefinition> byName = new HashMap<>();
		for (DynamicContentDefinition definition : definitions) byName.put(definition.name(), definition);
		ChemistryTree tree = ChemistryTree.build(index.snapshot(), byName.keySet(), name -> {
			DynamicContentDefinition definition = byName.get(name);
			return definition == null ? null : DynamicContentObjects.createStack(definition);
		});
		int[] frames = new int[tree.nodes().size()];
		int[] colors = new int[tree.nodes().size()];
		for (int node = 0; node < frames.length; node++) {
			DynamicContentDefinition definition = byName.get(tree.nodes().get(node).name());
			DynamicRarity rarity = definition == null ? DynamicRarity.COMMON : definition.rarityTier();
			frames[node] = frameOf(rarity);
			TextColor color = TextColor.fromLegacyFormat(rarity.color());
			colors[node] = 0xFF000000 | (color == null ? 0xFFFFFF : color.getValue());
		}
		current = new Graph(index.snapshot(), definitions, tree, new ChemistryTreeLayout(tree), frames, colors);
		cached = current;
		return current;
	}

	static void forget() {
		cached = null;
		savedZoom = -1;
		openedViewer = null;
		openedFrom = null;
	}

	@Override
	protected void init() {
		graph = graph();
		windowWidth = Math.max(120, width - 40);
		windowHeight = Math.max(80, height - 40);
		windowX = (width - windowWidth) / 2;
		windowY = (height - windowHeight) / 2;
		insideX = windowX + 9;
		insideY = windowY + 18;
		insideWidth = windowWidth - 18;
		insideHeight = windowHeight - 27;
		if (zoom < 0) {
			if (savedZoom > 0) {
				zoom = savedZoom;
				offsetX = savedX;
				offsetY = savedY;
			} else {
				fit();
			}
		}
		clamp();
	}

	/** Starting view: the whole tree if that stays legible, otherwise its left (vanilla-side) end. */
	private void fit() {
		ChemistryTreeLayout layout = graph.layout();
		float fitAll = Math.min((insideWidth - 2.0F * PADDING) / Math.max(1, layout.width()),
				(insideHeight - 2.0F * PADDING) / Math.max(1, layout.height()));
		zoom = Mth.clamp(fitAll, 0.5F, 1.0F);
		offsetX = PADDING;
		offsetY = (insideHeight - layout.height() * zoom) / 2.0;
	}

	/** Keeps some of the drawing on screen; a drawing smaller than the window is centred on that axis. */
	private void clamp() {
		ChemistryTreeLayout layout = graph.layout();
		offsetX = clampAxis(offsetX, layout.width() * zoom, insideWidth);
		offsetY = clampAxis(offsetY, layout.height() * zoom, insideHeight);
	}

	private static double clampAxis(double offset, double size, int window) {
		if (size + 2 * PADDING <= window) return (window - size) / 2.0;
		return Mth.clamp(offset, window - size - PADDING, PADDING);
	}

	private void save() {
		savedZoom = zoom;
		savedX = offsetX;
		savedY = offsetY;
	}

	@Override
	public void tick() {
		Graph latest = graph();
		if (latest != graph) {
			graph = latest;
			hovered = -1;
			clamp();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		ChemistryTree tree = graph.tree();
		hovered = dragging ? -1 : nodeAt(mouseX, mouseY);
		graphics.enableScissor(insideX, insideY, insideX + insideWidth, insideY + insideHeight);
		drawBackground(graphics);
		drawEdges(graphics, tree);
		drawNodes(graphics, tree);
		if (tree.nodes().isEmpty()) {
			graphics.centeredText(font, Component.translatable("screen.little_chemistry.chemistry_tree.empty"),
					insideX + insideWidth / 2, insideY + insideHeight / 2 - 4, 0xFFA0A0A0);
		}
		graphics.disableScissor();
		drawWindow(graphics);
		graphics.text(font, title, windowX + 8, windowY + 6, 0xFF404040, false);
		if (hovered >= 0) drawTooltip(graphics, tree.nodes().get(hovered), mouseX, mouseY);
	}

	/** One repeating quad rather than a blit per tile, which would be over a thousand GUI elements a frame. */
	private void drawBackground(GuiGraphicsExtractor graphics) {
		float u = (float) (-offsetX / 16.0);
		float v = (float) (-offsetY / 16.0);
		graphics.blit(minecraft.getTextureManager().getTexture(BACKGROUND).getTextureView(),
				RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST), insideX, insideY,
				insideX + insideWidth, insideY + insideHeight, u, u + insideWidth / 16.0F, v, v + insideHeight / 16.0F);
		graphics.fill(insideX, insideY, insideX + insideWidth, insideY + insideHeight, 0xB0101014);
	}

	/** Nine-slices the advancements window so it stretches to any size. */
	private void drawWindow(GuiGraphicsExtractor graphics) {
		int corner = 30;
		int[] xs = {windowX, windowX + corner, windowX + windowWidth - corner, windowX + windowWidth};
		int[] ys = {windowY, windowY + corner, windowY + windowHeight - corner, windowY + windowHeight};
		int[] us = {0, corner, 252 - corner, 252};
		int[] vs = {0, corner, 140 - corner, 140};
		for (int column = 0; column < 3; column++) {
			for (int row = 0; row < 3; row++) {
				int w = xs[column + 1] - xs[column];
				int h = ys[row + 1] - ys[row];
				if (w <= 0 || h <= 0) continue;
				if (column == 1 && row == 1) continue;
				graphics.blit(RenderPipelines.GUI_TEXTURED, WINDOW, xs[column], ys[row], us[column], vs[row], w, h,
						us[column + 1] - us[column], vs[row + 1] - vs[row], 256, 256);
			}
		}
	}

	private void drawEdges(GuiGraphicsExtractor graphics, ChemistryTree tree) {
		ChemistryTreeLayout layout = graph.layout();
		List<ChemistryTree.Edge> lit = new ArrayList<>();
		for (ChemistryTree.Edge edge : tree.edges()) {
			if (hovered >= 0 && (edge.to() == hovered || edge.from() == hovered)) {
				lit.add(edge);
				continue;
			}
			int color = hovered >= 0 ? EDGE_FADED : edge.primary() ? EDGE : EDGE_SECONDARY;
			drawEdge(graphics, layout, edge, color, false);
		}
		for (ChemistryTree.Edge edge : lit) {
			drawEdge(graphics, layout, edge, edge.to() == hovered ? EDGE_INGREDIENT : EDGE_PRODUCT, true);
		}
	}

	/** A straight line from the ingredient's right side to the product's left side, drawn as a rotated fill. */
	private void drawEdge(GuiGraphicsExtractor graphics, ChemistryTreeLayout layout, ChemistryTree.Edge edge, int color,
			boolean thick) {
		int fromX = layout.x(edge.from());
		int toX = layout.x(edge.to());
		boolean forward = fromX + NODE <= toX;
		double x0 = screenX(forward ? fromX + NODE : fromX + NODE / 2.0);
		double y0 = screenY(layout.y(edge.from()) + NODE / 2.0);
		double x1 = screenX(forward ? toX : toX + NODE / 2.0);
		double y1 = screenY(layout.y(edge.to()) + NODE / 2.0);
		if (Math.max(x0, x1) < insideX || Math.min(x0, x1) > insideX + insideWidth
				|| Math.max(y0, y1) < insideY || Math.min(y0, y1) > insideY + insideHeight) return;
		double length = Math.hypot(x1 - x0, y1 - y0);
		if (length < 1) return;
		graphics.pose().pushMatrix();
		graphics.pose().translate((float) x0, (float) y0);
		graphics.pose().rotate((float) Math.atan2(y1 - y0, x1 - x0));
		graphics.fill(0, thick ? -1 : 0, (int) Math.ceil(length), 1, color);
		graphics.pose().popMatrix();
	}

	private void drawNodes(GuiGraphicsExtractor graphics, ChemistryTree tree) {
		ChemistryTreeLayout layout = graph.layout();
		double left = -offsetX / zoom - NODE;
		double top = -offsetY / zoom - NODE;
		double right = (insideWidth - offsetX) / zoom;
		double bottom = (insideHeight - offsetY) / zoom;
		boolean[] related = related(tree);
		// Icons this small are unreadable, and each one costs a full item render every frame.
		boolean icons = zoom >= ICON_ZOOM;
		graphics.pose().pushMatrix();
		graphics.pose().translate((float) (insideX + offsetX), (float) (insideY + offsetY));
		graphics.pose().scale(zoom, zoom);
		for (int node = 0; node < tree.nodes().size(); node++) {
			int x = layout.x(node);
			int y = layout.y(node);
			if (x < left || x > right || y < top || y > bottom) continue;
			ChemistryTree.Node current = tree.nodes().get(node);
			boolean lit = related == null || related[node];
			int frame = graph.frames()[node];
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, lit ? FRAMES[frame] : DIM_FRAMES[frame], x, y, NODE, NODE);
			if (icons) {
				graphics.item(current.stack(), x + 5, y + 5);
			} else {
				graphics.fill(x + 7, y + 7, x + NODE - 7, y + NODE - 7, graph.colors()[node]);
			}
			if (!lit) graphics.fill(x + 2, y + 2, x + NODE - 2, y + NODE - 2, 0x90000000);
		}
		graphics.pose().popMatrix();
	}

	/** Nodes to keep bright while hovering: the hovered one, its ingredients and its products. */
	private boolean @Nullable [] related(ChemistryTree tree) {
		if (hovered < 0) return null;
		boolean[] related = new boolean[tree.nodes().size()];
		related[hovered] = true;
		ChemistryTree.Node node = tree.nodes().get(hovered);
		for (int ingredient : node.ingredients()) related[ingredient] = true;
		for (int product : node.products()) related[product] = true;
		return related;
	}

	/** Advancement frame by rarity: task for common and uncommon, goal for rare and epic, challenge above. */
	private static int frameOf(DynamicRarity rarity) {
		return switch (rarity) {
			case COMMON, UNCOMMON -> 0;
			case RARE, EPIC -> 1;
			case LEGENDARY, MYTHICAL -> 2;
		};
	}

	private void drawTooltip(GuiGraphicsExtractor graphics, ChemistryTree.Node node, int mouseX, int mouseY) {
		List<ClientTooltipComponent> lines = new ArrayList<>();
		DynamicContentDefinition definition = DynamicContentCatalog.find(node.name());
		MutableComponent name = node.stack().getHoverName().copy();
		if (definition != null) name = name.withStyle(definition.rarityTier().color());
		lines.add(ClientTooltipComponent.create(name.getVisualOrderText()));
		if (!node.madeIn().isEmpty()) {
			MutableComponent source = Component.literal(node.madeIn()).withStyle(ChatFormatting.GRAY);
			if (node.recipes() > 1) {
				source.append(Component.literal(" (" + node.recipes() + " recipes)").withStyle(ChatFormatting.DARK_GRAY));
			}
			lines.add(ClientTooltipComponent.create(source.getVisualOrderText()));
		}
		if (!node.inputs().isEmpty()) lines.add(new Icons(node.inputs()));
		graphics.nextStratum();
		graphics.tooltip(font, lines, mouseX, mouseY, DefaultTooltipPositioner.INSTANCE, null, true);
	}

	/** A row (or a few) of ingredient icons with their counts inside the hover tooltip. */
	private record Icons(List<ItemStack> stacks) implements ClientTooltipComponent {
		private static final int PER_ROW = 9;

		@Override
		public int getHeight(Font font) {
			return (stacks.size() + PER_ROW - 1) / PER_ROW * 18 + 2;
		}

		@Override
		public int getWidth(Font font) {
			return Math.min(PER_ROW, stacks.size()) * 18;
		}

		@Override
		public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
			for (int index = 0; index < stacks.size(); index++) {
				int itemX = x + index % PER_ROW * 18;
				int itemY = y + 2 + index / PER_ROW * 18;
				graphics.item(stacks.get(index), itemX, itemY);
				graphics.itemDecorations(font, stacks.get(index), itemX, itemY);
			}
		}
	}

	private double screenX(double treeX) {
		return insideX + offsetX + treeX * zoom;
	}

	private double screenY(double treeY) {
		return insideY + offsetY + treeY * zoom;
	}

	private boolean inside(double mouseX, double mouseY) {
		return mouseX >= insideX && mouseY >= insideY && mouseX < insideX + insideWidth && mouseY < insideY + insideHeight;
	}

	private int nodeAt(double mouseX, double mouseY) {
		if (!inside(mouseX, mouseY)) return -1;
		double treeX = (mouseX - insideX - offsetX) / zoom;
		double treeY = (mouseY - insideY - offsetY) / zoom;
		ChemistryTreeLayout layout = graph.layout();
		for (int node = 0; node < graph.tree().nodes().size(); node++) {
			int x = layout.x(node);
			int y = layout.y(node);
			if (treeX >= x + 2 && treeY >= y + 2 && treeX < x + NODE - 2 && treeY < y + NODE - 2) return node;
		}
		return -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		if (!inside(event.x(), event.y())) return false;
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			dragging = true;
			dragDistance = 0;
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			int node = nodeAt(event.x(), event.y());
			if (node >= 0) openViewer(graph.tree().nodes().get(node), RecipeViewerScreen.Mode.USES);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!dragging || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseDragged(event, dx, dy);
		dragDistance += Math.abs(dx) + Math.abs(dy);
		offsetX += dx;
		offsetY += dy;
		clamp();
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			dragging = false;
			if (dragDistance < 3) {
				int node = nodeAt(event.x(), event.y());
				if (node >= 0) openViewer(graph.tree().nodes().get(node), RecipeViewerScreen.Mode.RECIPES);
			}
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (!inside(mouseX, mouseY) || scrollY == 0) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		float next = Mth.clamp(zoom * (float) Math.pow(1.2, scrollY), MIN_ZOOM, MAX_ZOOM);
		double treeX = (mouseX - insideX - offsetX) / zoom;
		double treeY = (mouseY - insideY - offsetY) / zoom;
		zoom = next;
		offsetX = mouseX - insideX - treeX * zoom;
		offsetY = mouseY - insideY - treeY * zoom;
		clamp();
		return true;
	}

	private void openViewer(ChemistryTree.Node node, RecipeViewerScreen.Mode mode) {
		if (node.stack().isEmpty()) return;
		save();
		if (RecipeViewerScreen.show(node.stack(), mode, true)) {
			openedViewer = minecraft.gui.screen();
			openedFrom = this;
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (ChemistryTreeClient.TREE.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		save();
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}
}
