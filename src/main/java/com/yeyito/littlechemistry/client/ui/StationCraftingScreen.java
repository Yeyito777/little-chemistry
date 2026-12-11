package com.yeyito.littlechemistry.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.crafting.AiRecipeMenuAccess;
import com.yeyito.littlechemistry.gameplay.uimixin.SlotPositionAccessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static com.yeyito.littlechemistry.client.ui.StationStyle.*;

/**
 * Little Chemistry's crafting table and crafting stations: one dark panel with the request box, the 3x3 grid, the
 * station's work (hand crank, power, automation) and result, the judge's verdict with what is missing, and the world's
 * goals beside it. Replaces vanilla's crafting screen for every {@link CraftingMenu} (tables, the portable table, and
 * stations that open one); the menu and its slots are vanilla's, only moved.
 */
public class StationCraftingScreen extends AbstractContainerScreen<CraftingMenu> {
	static final int W = 280;
	static final int H = 230;
	static final int GRID_X = 10;
	static final int GRID_Y = 44;
	static final int ARROW_X = 68;
	static final int ARROW_Y = 63;
	static final int RESULT_X = 98;
	static final int RESULT_Y = 54;
	static final int CARD_X = 132;
	static final int CARD_Y = 40;
	static final int CARD_H = 92;
	static final int INV_Y = H - 82;
	static final int GOALS_W = 136;
	static final int MAKE_W = 36;

	private EditBox request;
	private boolean goalsOpen;
	private int goalsScroll;
	private int cardScroll;
	private int cardMax;
	private String cardKey = "";
	private int[] cardArea;
	private boolean cranking;
	private double crankAngle;
	private final List<Hover> hovers = new ArrayList<>();

	private record Hover(int x, int y, int w, int h, List<Component> lines, Runnable click) {
		boolean contains(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	public StationCraftingScreen(CraftingMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, W, H);
	}

	@Override
	protected void init() {
		super.init();
		if (goalsOpen) {
			int start = Math.max(2, (width - W - GOALS_W - 2) / 2);
			leftPos = start + GOALS_W + 2;
		}
		moveSlots();
		String previous = request == null ? "" : request.getValue();
		request = new EditBox(font, leftPos + 13, topPos + 23, W - 26 - MAKE_W, 10, Component.literal("Request"));
		request.setBordered(false);
		request.setMaxLength(120);
		request.setTextColor(TEXT);
		request.setHint(Component.literal("Request").withColor(FAINT));
		request.setValue(previous);
		request.setResponder(text -> CraftPanel.draft(menu, text.trim()));
		CraftPanel.draft(menu, previous.trim());
		addRenderableWidget(request);
	}

	/** Grid, result and inventory slots in this layout (positions only; the menu is vanilla's). */
	private void moveSlots() {
		for (Slot slot : menu.slots) {
			int index = slot.index;
			int x;
			int y;
			if (index == 0) {
				x = RESULT_X + 5;
				y = RESULT_Y + 5;
			} else if (index <= 9) {
				x = GRID_X + 1 + ((index - 1) % 3) * 18;
				y = GRID_Y + 1 + ((index - 1) / 3) * 18;
			} else if (index <= 36) {
				x = (W - 162) / 2 + 1 + ((index - 10) % 9) * 18;
				y = INV_Y + 1 + ((index - 10) / 9) * 18;
			} else if (index <= 45) {
				x = (W - 162) / 2 + 1 + (index - 37) * 18;
				y = INV_Y + 59;
			} else {
				continue;
			}
			((SlotPositionAccessor) slot).littleChemistry$setX(x);
			((SlotPositionAccessor) slot).littleChemistry$setY(y);
		}
	}

	private int recipeState() {
		return menu instanceof AiRecipeMenuAccess access ? access.littleChemistry$getRecipeState()
				: AiRecipeMenuAccess.EMPTY_OR_VALID;
	}

	// ---- drawing ------------------------------------------------------------------------------------------------

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		hovers.clear();
		cardArea = null;
		int x = leftPos;
		int y = topPos;
		if (goalsOpen) drawGoals(g, x - GOALS_W - 2, y, mouseX, mouseY);
		panel(g, x, y, W, H);
		CraftPanel.Work work = CraftPanel.work(menu);
		drawHeader(g, x, y, work);
		drawRequest(g, x, y, mouseX, mouseY);
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 3; c++) slot(g, x + GRID_X + c * 18, y + GRID_Y + r * 18, 18, SLOT_RING);
		}
		drawWork(g, x, y, work, mouseX, mouseY);
		ItemStack result = menu.getSlot(0).getItem();
		slot(g, x + RESULT_X, y + RESULT_Y, 26, result.isEmpty() ? SLOT_RING : ACCENT_DARK);
		drawCard(g, x + CARD_X, y + CARD_Y, W - 8 - CARD_X, CARD_H, result, mouseX, mouseY);
		hline(g, x + 8, x + W - 8, y + CARD_Y + CARD_H + 3, RING);
		for (int r = 0; r < 4; r++) {
			int rowY = y + INV_Y + (r == 3 ? 58 : r * 18);
			for (int c = 0; c < 9; c++) slot(g, x + (W - 162) / 2 + c * 18, rowY, 18, SLOT_RING);
		}
		drawGoalsTab(g, x, y, mouseX, mouseY);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
		// the panel draws its own title
	}

	private void drawHeader(GuiGraphicsExtractor g, int x, int y, CraftPanel.Work work) {
		g.text(font, StationStyle.fit(font, title.getString(), 150), x + 8, y + 7, TEXT, true);
		if (work == null) return;
		String tier = "Tier " + work.tier();
		int tx = x + W - 8 - font.width(tier);
		g.text(font, tier, tx, y + 7, DIM, false);
		modeGlyph(g, tx - 12, y + 6, work.mode(), work.mode() == CraftPanel.WorkMode.MANUAL ? DIM : ACCENT);
		List<Component> lines = new ArrayList<>();
		lines.add(Component.literal(title.getString() + ", tier " + work.tier()).withColor(TEXT));
		lines.add(Component.literal(work.depthCap() < 0 ? "Makes anything, however many steps from basics"
				: "Makes things up to " + work.depthCap() + (work.depthCap() == 1 ? " step" : " steps") + " from basics")
				.withColor(DIM));
		lines.add(Component.literal(switch (work.mode()) {
			case MANUAL -> "Worked by hand";
			case POWERED -> "Runs on charge";
			case AUTOMATED -> "Runs by itself, fed by hoppers";
		}).withColor(DIM));
		hovers.add(new Hover(tx - 12, y + 5, x + W - 8 - (tx - 12), 11, lines, null));
	}

	private void drawRequest(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
		int bx = x + 8;
		int by = y + 19;
		int bw = W - 16;
		g.fill(bx, by, bx + bw, by + 15, SLOT_BG);
		hline(g, bx, bx + bw, by + 14, request.isFocused() ? ACCENT : SLOT_RING);
		int state = recipeState();
		boolean available = state == AiRecipeMenuAccess.MAKE_RECIPE_AVAILABLE;
		boolean making = state == AiRecipeMenuAccess.GENERATING;
		if (available || making) {
			int mx = bx + bw - MAKE_W;
			boolean hovered = available && mouseX >= mx && mouseY >= by && mouseX < bx + bw && mouseY < by + 15;
			g.fill(mx, by, bx + bw, by + 15, available ? (hovered ? 0xFF2E8F80 : ACCENT_DARK) : TRACK);
			String label = making ? dots("", 3) : "Make";
			g.text(font, label, mx + (MAKE_W - font.width(label)) / 2, by + 4, available ? TEXT : DIM, available);
			if (available) hovers.add(new Hover(mx, by, MAKE_W, 15, List.of(), this::make));
		}
	}

	private void drawWork(GuiGraphicsExtractor g, int x, int y, CraftPanel.Work work, int mouseX, int mouseY) {
		int ax = x + ARROW_X;
		int ay = y + ARROW_Y;
		double progress = work == null ? 0 : work.progress();
		arrow(g, ax, ay, 24, progress, work != null && work.state() == CraftPanel.WorkState.DONE ? OK : ACCENT);
		if (work == null) return;
		switch (work.mode()) {
			case MANUAL -> {
				int cx = ax + 12;
				int cy = ay + 26;
				boolean hovered = Math.hypot(mouseX - cx, mouseY - cy) <= 10;
				crank(g, cx, cy, crankAngle, cranking, hovered);
			}
			case POWERED, AUTOMATED -> {
				if (work.hasCharge()) {
					boolean none = work.state() == CraftPanel.WorkState.NO_POWER || work.charge() <= 0;
					bar(g, ax, ay + 14, 24, 3, work.charge(), none ? BAD : work.charge() < 0.15 ? WARN : ACCENT);
					if (none) {
						String label = "No power";
						g.text(font, label, ax + 12 - font.width(label) / 2, ay + 20, BAD, false);
					}
				}
			}
		}
		if (work.state() == CraftPanel.WorkState.OVER_CAP && work.requiredTier() > 0) {
			String label = "Needs tier " + work.requiredTier();
			g.text(font, label, ax + 12 - font.width(label) / 2, ay + 38, WARN, false);
		}
	}

	/** The verdict, or with none the result's name, tier, and description. */
	private void drawCard(GuiGraphicsExtractor g, int x, int y, int w, int h, ItemStack result, int mouseX, int mouseY) {
		CraftPanel.Verdict verdict = CraftPanel.verdict(menu);
		boolean generating = recipeState() == AiRecipeMenuAccess.GENERATING;
		if (verdict != null && verdict.state() != CraftPanel.VerdictState.IDLE) {
			drawVerdict(g, x, y, w, h, verdict, mouseX, mouseY);
		} else if (generating) {
			card(g, x, y, w, h, ACCENT);
			g.text(font, dots("Inventing", 3), x + 7, y + 5, ACCENT, true);
		} else if (!result.isEmpty()) {
			drawResult(g, x, y, w, h, result);
		}
	}

	private void drawVerdict(GuiGraphicsExtractor g, int x, int y, int w, int h, CraftPanel.Verdict verdict, int mouseX,
			int mouseY) {
		int edge = switch (verdict.state()) {
			case REFUSED, FAILED -> BAD;
			case GRANTED, READY -> OK;
			case BUILDING -> ACCENT;
			case JUDGING, IDLE -> WARN;
		};
		card(g, x, y, w, h, edge);
		String headline = verdict.state() == CraftPanel.VerdictState.JUDGING
				? dots(verdict.headline().isEmpty() ? "Considering" : verdict.headline().replaceAll("[.\u2026]+$", ""), 3)
				: verdict.state() == CraftPanel.VerdictState.BUILDING && verdict.headline().isEmpty()
				? dots("Inventing", 3) : verdict.headline();
		g.text(font, StationStyle.fit(font, headline, w - 12), x + 7, y + 5, edge, true);
		drawBody(g, x, y + 16, w, y + h - 3, verdict.state() + "|" + verdict.reason(),
				List.of(Component.literal(verdict.reason())), verdict.needs());
	}

	/**
	 * A card's body: paragraphs wrapped to the card, then the needs. Nothing is ever cut: when it overflows, the body
	 * scrolls with the mouse wheel and shows a scroll bar. {@code key} resets the scroll when the content changes.
	 */
	private void drawBody(GuiGraphicsExtractor g, int x, int top, int w, int bottom, String key,
			List<Component> paragraphs, List<CraftPanel.Need> needs) {
		List<FormattedCharSequence> lines = wrapAll(paragraphs, w - 14);
		int content = lines.size() * 9 + (needs.isEmpty() ? 0 : 3 + needs.size() * 20);
		boolean overflow = content > bottom - top;
		if (overflow) {
			lines = wrapAll(paragraphs, w - 18);
			content = lines.size() * 9 + (needs.isEmpty() ? 0 : 3 + needs.size() * 20);
		}
		if (!key.equals(cardKey)) {
			cardKey = key;
			cardScroll = 0;
		}
		cardMax = Math.max(0, content - (bottom - top));
		cardScroll = Math.min(cardScroll, cardMax);
		cardArea = new int[] {x, top, w, bottom - top};
		g.enableScissor(x + 1, top, x + w - 1, bottom);
		int ty = top - cardScroll;
		for (FormattedCharSequence line : lines) {
			if (ty + 9 > top && ty < bottom) g.text(font, line, x + 7, ty, DIM, false);
			ty += 9;
		}
		ty += 3;
		for (CraftPanel.Need need : needs) {
			if (ty + 20 > top && ty < bottom) drawNeed(g, x + 6, ty, w - (overflow ? 16 : 12), need, top, bottom);
			ty += 20;
		}
		g.disableScissor();
		if (overflow) {
			int track = bottom - top;
			int thumb = Math.max(8, track * track / content);
			int ty0 = top + (track - thumb) * cardScroll / Math.max(1, cardMax);
			g.fill(x + w - 5, top, x + w - 3, bottom, TRACK);
			g.fill(x + w - 5, ty0, x + w - 3, ty0 + thumb, DIM);
		}
	}

	private List<FormattedCharSequence> wrapAll(List<Component> paragraphs, int width) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		for (Component paragraph : paragraphs) lines.addAll(font.split(paragraph, width));
		return lines;
	}

	private void drawNeed(GuiGraphicsExtractor g, int x, int y, int w, CraftPanel.Need need, int top, int bottom) {
		slot(g, x, y, 18, need.exists() ? SLOT_RING : LootTint.argb(NEW, 0x90));
		if (!need.icon().isEmpty()) {
			LootTint.slot(g, x + 1, y + 1, need.icon());
			g.item(need.icon(), x + 1, y + 1);
		} else if (need.kind() == CraftPanel.NeedKind.TIER) {
			g.text(font, "T", x + 7, y + 5, WARN, false);
		} else {
			g.text(font, "?", x + 7, y + 5, need.exists() ? DIM : NEW, false);
		}
		int lx = x + 22;
		g.text(font, StationStyle.fit(font, need.label(), w - 22), lx, y + 1, need.exists() ? TEXT : NEW, true);
		String kind = switch (need.kind()) {
			case INGREDIENT -> "Ingredient";
			case STATION -> "Station";
			case TIER, OTHER -> null;
		};
		int sx = lx;
		if (kind != null) {
			g.text(font, kind, sx, y + 10, FAINT, false);
			sx += font.width(kind) + 4;
		}
		if (!need.exists()) badge(g, font, sx, y + 9, "New goal", NEW);
		List<Component> lines = new ArrayList<>();
		lines.add(Component.literal(need.label()).withColor(need.exists() ? TEXT : NEW));
		if (!need.exists()) lines.add(Component.literal("Not invented yet: added to your goals").withColor(DIM));
		CraftPanel.Goal goal = goal(need.goalId());
		String about = !need.description().isEmpty() ? need.description() : goal != null ? goal.description() : "";
		wrapInto(lines, about, DIM);
		int hy = Math.max(y, top);
		int hh = Math.min(y + 19, bottom) - hy;
		if (hh > 0) hovers.add(new Hover(x, hy, w, hh, lines, null));
	}

	private void drawResult(GuiGraphicsExtractor g, int x, int y, int w, int h, ItemStack result) {
		DynamicRarity rarity = LootTint.tier(result);
		int color = 0xFF000000 | rarity.rgb();
		card(g, x, y, w, h, rarity == DynamicRarity.COMMON ? RING_HI : color);
		g.text(font, StationStyle.fit(font, result.getHoverName().getString(), w - 12), x + 7, y + 5, color, true);
		List<Component> paragraphs = new ArrayList<>();
		if (rarity != DynamicRarity.COMMON) {
			paragraphs.add(Component.literal(rarity.label() + " Item").withColor(LootTint.scale(rarity.rgb(), 0.62f)));
		}
		paragraphs.addAll(paragraphs(Screen.getTooltipFromItem(minecraft, result), rarity.label() + " Item"));
		drawBody(g, x, y + 16, w, y + h - 3, "item|" + result.getItem() + "|" + result.getHoverName().getString(),
				paragraphs, List.of());
	}

	/**
	 * Tooltip lines (after the name) as paragraphs for a wider or narrower box: lines already wrapped for the tooltip
	 * join back up while they share a colour and the earlier one doesn't end a heading (":").
	 */
	private static List<Component> paragraphs(List<Component> tooltip, String skip) {
		List<Component> out = new ArrayList<>();
		MutableComponent current = null;
		Object currentColor = null;
		for (int i = 1; i < tooltip.size(); i++) {
			Component line = tooltip.get(i);
			String text = line.getString();
			if (text.isBlank() || text.equals(skip)) {
				current = null;
				continue;
			}
			Object color = line.getStyle().getColor();
			if (color == null && !line.getSiblings().isEmpty()) color = line.getSiblings().getFirst().getStyle().getColor();
			if (current != null && java.util.Objects.equals(color, currentColor) && !current.getString().endsWith(":")
					&& !text.startsWith(" ")) {
				current.append(" ").append(line);
			} else {
				current = Component.empty().append(line);
				currentColor = color;
				out.add(current);
			}
		}
		return out;
	}

	private void drawGoalsTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
		List<CraftPanel.Goal> goals = CraftPanel.goals();
		if (goals.isEmpty() && !goalsOpen) return;
		int tx = x - 12;
		int ty = y + 24;
		boolean hovered = mouseX >= tx && mouseY >= ty && mouseX < x && mouseY < ty + 40;
		if (!goalsOpen) {
			g.fill(tx, ty, x, ty + 40, BLACK);
			g.fill(tx + 1, ty + 1, x, ty + 39, hovered ? RING_HI : RING);
			g.fill(tx + 2, ty + 2, x, ty + 38, BG);
			long open = goals.stream().filter(goal -> !goal.made()).count();
			goalsGlyph(g, tx + 3, ty + 9, hovered ? TEXT : DIM);
			String count = Long.toString(open);
			g.text(font, count, tx + 7 - font.width(count) / 2, ty + 23, open > 0 ? NEW : DIM, false);
			hovers.add(new Hover(tx, ty, 12, 40, List.of(Component.literal("Goals").withColor(TEXT),
					Component.literal(open + " open").withColor(DIM)),
					() -> toggleGoals(true)));
		}
	}

	/** Adds {@code text} to tooltip lines, wrapped to a readable width. */
	private void wrapInto(List<Component> lines, String text, int color) {
		if (text == null || text.isEmpty()) return;
		for (FormattedText line : font.getSplitter().splitLines(text, 200, Style.EMPTY)) {
			lines.add(Component.literal(line.getString()).withColor(color));
		}
	}

	/** A 7x9 checklist: three rows of a box and a line, the first ticked. */
	private static void goalsGlyph(GuiGraphicsExtractor g, int x, int y, int color) {
		for (int row = 0; row < 3; row++) {
			int ry = y + row * 4;
			g.fill(x, ry, x + 2, ry + 2, row == 0 ? OK : color);
			g.fill(x + 3, ry, x + 7, ry + 1, color);
		}
	}

	private void drawGoals(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
		panel(g, x, y, GOALS_W, H);
		List<CraftPanel.Goal> goals = sortedGoals();
		g.text(font, "Goals", x + 8, y + 7, TEXT, true);
		long open = goals.stream().filter(goal -> !goal.made()).count();
		String count = open + " open";
		g.text(font, count, x + GOALS_W - 18 - font.width(count), y + 7, FAINT, false);
		boolean closeHovered = mouseX >= x + GOALS_W - 14 && mouseY >= y + 5 && mouseX < x + GOALS_W - 6 && mouseY < y + 15;
		g.text(font, "x", x + GOALS_W - 12, y + 6, closeHovered ? TEXT : FAINT, false);
		hovers.add(new Hover(x + GOALS_W - 14, y + 5, 8, 10, List.of(), () -> toggleGoals(false)));
		hline(g, x + 8, x + GOALS_W - 8, y + 18, RING);
		int top = y + 23;
		int bottom = y + H - 6;
		g.enableScissor(x + 2, top, x + GOALS_W - 2, bottom);
		int gy = top - goalsScroll;
		for (CraftPanel.Goal goal : goals) {
			List<FormattedCharSequence> description = StationStyle.wrap(font, goal.description(), GOALS_W - 24, 2);
			int height = 10 + description.size() * 9 + 11;
			boolean hovered = mouseX >= x + 4 && mouseY >= gy - 2 && mouseX < x + GOALS_W - 4 && mouseY < gy + height - 2
					&& mouseY >= top && mouseY < bottom;
			if (hovered) g.fill(x + 4, gy - 2, x + GOALS_W - 4, gy + height - 3, 0x18FFFFFF);
			int color = goal.made() ? OK : goal.mine() ? NEW : TEXT;
			g.fill(x + 8, gy + 3, x + 10, gy + 5, color);
			g.text(font, StationStyle.fit(font, goal.name(), GOALS_W - 24), x + 13, gy, color, true);
			int ly = gy + 10;
			for (FormattedCharSequence line : description) {
				g.text(font, line, x + 13, ly, DIM, false);
				ly += 9;
			}
			String where = goal.made() ? "Made" : goal.station().isEmpty() ? "" : "At: " + goal.station();
			g.text(font, StationStyle.fit(font, where, GOALS_W - 24), x + 13, ly + 1, FAINT, false);
			if (hovered) {
				// The panel cuts descriptions to two lines; the hover has all of it.
				List<Component> lines = new ArrayList<>();
				lines.add(Component.literal(goal.name()).withColor(color));
				wrapInto(lines, goal.description(), DIM);
				if (!goal.station().isEmpty() && !goal.made()) wrapInto(lines, "At: " + goal.station(), FAINT);
				if (!goal.neededFor().isEmpty()) wrapInto(lines, "Unlocks " + String.join(", ", goal.neededFor()), DIM);
				if (goal.made()) lines.add(Component.literal("Made").withColor(OK));
				hovers.add(new Hover(x + 4, Math.max(top, gy - 2), GOALS_W - 8, height, lines, goal.made() ? null : () -> {
					request.setValue(goal.name());
					setFocused(request);
					request.setFocused(true);
				}));
			}
			gy += height + 2;
		}
		g.disableScissor();
	}

	private void toggleGoals(boolean open) {
		goalsOpen = open;
		rebuildWidgets();
	}

	private List<CraftPanel.Goal> sortedGoals() {
		List<CraftPanel.Goal> goals = new ArrayList<>(CraftPanel.goals());
		goals.sort((a, b) -> {
			if (a.made() != b.made()) return a.made() ? 1 : -1;
			if (a.mine() != b.mine()) return a.mine() ? -1 : 1;
			return 0;
		});
		return goals;
	}

	private int goalsHeight() {
		int total = 0;
		for (CraftPanel.Goal goal : CraftPanel.goals()) {
			total += 10 + StationStyle.wrap(font, goal.description(), GOALS_W - 24, 2).size() * 9 + 11 + 2;
		}
		return total;
	}

	private CraftPanel.Goal goal(String id) {
		if (id == null) return null;
		for (CraftPanel.Goal goal : CraftPanel.goals()) if (id.equals(goal.id())) return goal;
		return null;
	}

	private static String dots(String text, int max) {
		int n = (int) ((System.currentTimeMillis() / 400) % (max + 1));
		return text + ".".repeat(n);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		if (hoveredSlot != null && hoveredSlot.hasItem()) return;
		for (Hover hover : hovers) {
			if (!hover.lines().isEmpty() && hover.contains(mouseX, mouseY)) {
				g.setComponentTooltipForNextFrame(font, hover.lines(), mouseX, mouseY);
				break;
			}
		}
	}

	// ---- input --------------------------------------------------------------------------------------------------

	@Override
	protected void containerTick() {
		super.containerTick();
		if (cranking) crankAngle += 0.45;
		CraftPanel.Work work = CraftPanel.work(menu);
		if (cranking && (work == null || work.mode() != CraftPanel.WorkMode.MANUAL)) stopCrank();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (Hover hover : hovers) {
				if (hover.click() != null && hover.contains(mx, my)) {
					hover.click().run();
					return true;
				}
			}
			CraftPanel.Work work = CraftPanel.work(menu);
			if (work != null && work.mode() == CraftPanel.WorkMode.MANUAL
					&& Math.hypot(mx - (leftPos + ARROW_X + 12), my - (topPos + ARROW_Y + 26)) <= 10) {
				cranking = true;
				CraftPanel.crank(menu, true);
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (cranking && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			stopCrank();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (goalsOpen && x < leftPos && x >= leftPos - GOALS_W - 2) {
			int max = Math.max(0, goalsHeight() - (H - 29));
			goalsScroll = Math.max(0, Math.min(max, goalsScroll - (int) (scrollY * 12)));
			return true;
		}
		if (cardArea != null && cardMax > 0 && x >= cardArea[0] && y >= cardArea[1] && x < cardArea[0] + cardArea[2]
				&& y < cardArea[1] + cardArea[3]) {
			cardScroll = Math.max(0, Math.min(cardMax, cardScroll - (int) (scrollY * 9)));
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (request != null && request.isFocused()) {
			if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
				submit();
				return true;
			}
			if (event.key() == InputConstants.KEY_ESCAPE) {
				request.setFocused(false);
				setFocused(null);
				return true;
			}
			request.keyPressed(event);
			return true;
		}
		return super.keyPressed(event);
	}

	private void submit() {
		CraftPanel.draft(menu, request.getValue().trim());
		if (recipeState() == AiRecipeMenuAccess.MAKE_RECIPE_AVAILABLE) make();
		else CraftPanel.sendRequest(menu, request.getValue().trim());
	}

	/** Make Recipe; the request draft travels with it. */
	private void make() {
		if (minecraft != null && minecraft.gameMode != null) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, AiRecipeMenuAccess.MAKE_RECIPE_BUTTON_ID);
		}
	}

	private void stopCrank() {
		if (!cranking) return;
		cranking = false;
		CraftPanel.crank(menu, false);
	}

	@Override
	public void removed() {
		stopCrank();
		super.removed();
	}
}
