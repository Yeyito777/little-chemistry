package com.yeyito.littlechemistry.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.client.judge.JudgeClient;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.crafting.AiRecipeMenuAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static com.yeyito.littlechemistry.client.ui.StationStyle.*;

/**
 * The craft request parts every crafting screen shares: the request box with Make, the verdict card (what the judge
 * said, what is missing), the result card, and the goals list with its tab. Screens place the parts; the dock keeps
 * their state (scroll, hovers) and handles their input.
 */
public final class CraftDock {
	static final int MAKE_W = 36;

	private final Screen screen;
	private final AbstractContainerMenu menu;
	private final java.util.function.Supplier<CraftPanel.Verdict> verdicts;
	private final Consumer<Boolean> goalsToggle;
	private EditBox request;
	private int goalsScroll;
	private int goalsMax;
	private int[] goalsArea;
	private int cardScroll;
	private int cardMax;
	private String cardKey = "";
	private int[] cardArea;
	private final List<Hover> hovers = new ArrayList<>();

	record Hover(int x, int y, int w, int h, List<Component> lines, Runnable click) {
		boolean contains(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	/** {@code goalsToggle} opens (true) or closes (false) the goals list wherever the screen shows it. */
	public CraftDock(Screen screen, AbstractContainerMenu menu, Consumer<Boolean> goalsToggle) {
		this.screen = screen;
		this.menu = menu;
		this.verdicts = () -> {
			CraftPanel.Verdict verdict = CraftPanel.verdict(menu);
			if (verdict != null && staleAfter(GRID_SEEN.put(menu.containerId, gridKey(menu)),
					gridKey(menu), verdict.state())) {
				JudgeClient.clear(menu.containerId);
				return CraftPanel.verdict(menu);
			}
			return verdict;
		};
		this.goalsToggle = goalsToggle;
	}

	/** The grid each menu id showed last, so a finished verdict goes away once the grid it was about changes. */
	private static final java.util.Map<Integer, String> GRID_SEEN = new java.util.HashMap<>();

	/**
	 * Whether a verdict is stale: it is finished (not judging or inventing) and the grid changed since it was last
	 * seen (a craft taken, an item moved, the 2x2 grid emptied by closing the inventory).
	 */
	static boolean staleAfter(@org.jspecify.annotations.Nullable String previous, String now,
			CraftPanel.VerdictState state) {
		boolean finished = switch (state) {
			case REFUSED, GRANTED, READY, FAILED -> true;
			case IDLE, JUDGING, BUILDING -> false;
		};
		return finished && previous != null && !previous.equals(now);
	}

	/** The menu's input slots (not the player's inventory, not result slots) as one comparable string. */
	private static String gridKey(AbstractContainerMenu menu) {
		StringBuilder key = new StringBuilder();
		for (net.minecraft.world.inventory.Slot slot : menu.slots) {
			if (slot.container instanceof net.minecraft.world.entity.player.Inventory
					|| slot instanceof net.minecraft.world.inventory.ResultSlot) continue;
			ItemStack stack = slot.getItem();
			key.append(slot.index).append('=');
			if (!stack.isEmpty()) key.append(stack.getItem()).append('x').append(stack.getCount())
					.append('#').append(stack.getComponentsPatch().hashCode());
			key.append(';');
		}
		return key.toString();
	}

	/** A dock with no menu (a screen of its own, like the bench wish): its card shows {@code verdicts}. */
	public CraftDock(Screen screen, java.util.function.Supplier<CraftPanel.Verdict> verdicts) {
		this.screen = screen;
		this.menu = null;
		this.goalsToggle = open -> { };
		this.verdicts = verdicts;
	}

	private static Font font() {
		return Minecraft.getInstance().font;
	}

	/** A (new) request box at this place, keeping what was typed; the screen adds it as a widget. */
	public EditBox request(int x, int y, int w) {
		String previous = request == null ? "" : request.getValue();
		request = new EditBox(font(), x, y, w, 10, Component.literal("Request"));
		request.setBordered(false);
		request.setMaxLength(120);
		request.setTextColor(TEXT);
		request.setHint(Component.literal("Request").withColor(FAINT));
		request.setValue(previous);
		if (menu != null) {
			request.setResponder(text -> CraftPanel.draft(menu, text.trim()));
			CraftPanel.draft(menu, previous.trim());
		}
		return request;
	}

	public EditBox request() {
		return request;
	}

	public int recipeState() {
		return menu instanceof AiRecipeMenuAccess access ? access.littleChemistry$getRecipeState()
				: AiRecipeMenuAccess.EMPTY_OR_VALID;
	}

	/** Starts a frame: hovers and scroll areas are rebuilt by the draws that follow. */
	public void begin() {
		hovers.clear();
		cardArea = null;
		goalsArea = null;
	}

	public void hover(int x, int y, int w, int h, List<Component> lines, Runnable click) {
		hovers.add(new Hover(x, y, w, h, lines, click));
	}

	// ---- drawing ------------------------------------------------------------------------------------------------

	/** The request row: the box's field (the EditBox draws its text over it) and Make while it can be pressed. */
	public void drawRequest(GuiGraphicsExtractor g, int bx, int by, int bw, int mouseX, int mouseY) {
		Font font = font();
		g.fill(bx, by, bx + bw, by + 15, SLOT_BG);
		hline(g, bx, bx + bw, by + 14, request != null && request.isFocused() ? ACCENT : SLOT_RING);
		int state = recipeState();
		boolean making = state == AiRecipeMenuAccess.GENERATING;
		boolean available = !making && (state == AiRecipeMenuAccess.MAKE_RECIPE_AVAILABLE || typed());
		if (available || making) {
			int mx = bx + bw - MAKE_W;
			boolean hovered = available && mouseX >= mx && mouseY >= by && mouseX < bx + bw && mouseY < by + 15;
			g.fill(mx, by, bx + bw, by + 15, available ? (hovered ? 0xFF2E8F80 : ACCENT_DARK) : TRACK);
			String label = making ? dots("", 3) : "Make";
			g.text(font, label, mx + (MAKE_W - font.width(label)) / 2, by + 4, available ? TEXT : DIM, available);
			if (available) hovers.add(new Hover(mx, by, MAKE_W, 15, List.of(), this::make));
		}
	}

	/** Whether there is a verdict (or an invention in progress) to show. */
	public boolean hasVerdict() {
		CraftPanel.Verdict verdict = verdicts.get();
		return verdict != null && verdict.state() != CraftPanel.VerdictState.IDLE
				|| recipeState() == AiRecipeMenuAccess.GENERATING;
	}

	/** The verdict, or with none the result's name, tier, and description ({@code result} may be empty). */
	public void drawCard(GuiGraphicsExtractor g, int x, int y, int w, int h, ItemStack result) {
		CraftPanel.Verdict verdict = verdicts.get();
		boolean generating = recipeState() == AiRecipeMenuAccess.GENERATING;
		if (verdict != null && verdict.state() != CraftPanel.VerdictState.IDLE) {
			drawVerdict(g, x, y, w, h, verdict);
		} else if (generating) {
			card(g, x, y, w, h, ACCENT);
			g.text(font(), dots("Inventing", 3), x + 7, y + 5, ACCENT, true);
		} else if (!result.isEmpty()) {
			drawResult(g, x, y, w, h, result);
		}
	}

	/** The key of what the card shows now; screens switch to the card when it changes. */
	public String verdictKey() {
		CraftPanel.Verdict verdict = verdicts.get();
		return verdict == null ? "" : verdict.state() + "|" + verdict.headline() + "|" + verdict.reason();
	}

	private void drawVerdict(GuiGraphicsExtractor g, int x, int y, int w, int h, CraftPanel.Verdict verdict) {
		int edge = switch (verdict.state()) {
			case REFUSED, FAILED -> BAD;
			case GRANTED, READY -> OK;
			case BUILDING -> ACCENT;
			case JUDGING, IDLE -> WARN;
		};
		card(g, x, y, w, h, edge);
		String headline = verdict.state() == CraftPanel.VerdictState.JUDGING
				? dots(verdict.headline().isEmpty() ? "Considering" : verdict.headline().replaceAll("[.…]+$", ""), 3)
				: verdict.state() == CraftPanel.VerdictState.BUILDING && verdict.headline().isEmpty()
				? dots("Inventing", 3) : verdict.headline();
		g.text(font(), StationStyle.fit(font(), headline, w - 12), x + 7, y + 5, edge, true);
		drawBody(g, x, y + 16, w, y + h - 3, verdict.state() + "|" + verdict.reason(),
				List.of(Component.literal(verdict.reason())), verdict.needs());
	}

	/**
	 * A card's body: paragraphs wrapped to the card, then the needs. Nothing is ever cut: when it overflows, the body
	 * scrolls with the mouse wheel and shows a scroll bar. {@code key} resets the scroll when the content changes.
	 */
	private void drawBody(GuiGraphicsExtractor g, int x, int top, int w, int bottom, String key,
			List<Component> paragraphs, List<CraftPanel.Need> needs) {
		Font font = font();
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
		if (overflow) scrollBar(g, x + w - 5, top, bottom, content, cardScroll, cardMax);
	}

	private static void scrollBar(GuiGraphicsExtractor g, int x, int top, int bottom, int content, int scroll, int max) {
		int track = bottom - top;
		int thumb = Math.max(8, track * track / Math.max(1, content));
		int ty0 = top + (track - thumb) * scroll / Math.max(1, max);
		g.fill(x, top, x + 2, bottom, TRACK);
		g.fill(x, ty0, x + 2, ty0 + thumb, DIM);
	}

	private static List<FormattedCharSequence> wrapAll(List<Component> paragraphs, int width) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		for (Component paragraph : paragraphs) lines.addAll(font().split(paragraph, width));
		return lines;
	}

	private void drawNeed(GuiGraphicsExtractor g, int x, int y, int w, CraftPanel.Need need, int top, int bottom) {
		Font font = font();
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
		g.text(font(), StationStyle.fit(font(), result.getHoverName().getString(), w - 12), x + 7, y + 5, color, true);
		List<Component> paragraphs = new ArrayList<>();
		if (rarity != DynamicRarity.COMMON) {
			paragraphs.add(Component.literal(rarity.label() + " Item").withColor(LootTint.scale(rarity.rgb(), 0.62f)));
		}
		paragraphs.addAll(paragraphs(Screen.getTooltipFromItem(Minecraft.getInstance(), result), rarity.label() + " Item"));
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

	/**
	 * The goals tab: 12x40 hanging off the left edge at ({@code edgeX}, {@code y}), a checklist glyph and the open
	 * count; {@code open} draws it lit (the list is showing). Nothing when there are no goals and the list is shut.
	 */
	public void drawGoalsTab(GuiGraphicsExtractor g, int edgeX, int y, int mouseX, int mouseY, boolean open) {
		List<CraftPanel.Goal> goals = CraftPanel.goals();
		if (goals.isEmpty() && !open) return;
		Font font = font();
		int tx = edgeX - 12;
		boolean hovered = mouseX >= tx && mouseY >= y && mouseX < edgeX && mouseY < y + 40;
		g.fill(tx, y, edgeX, y + 40, BLACK);
		g.fill(tx + 1, y + 1, edgeX, y + 39, hovered || open ? RING_HI : RING);
		g.fill(tx + 2, y + 2, edgeX, y + 38, BG);
		long count = goals.stream().filter(goal -> !goal.made()).count();
		goalsGlyph(g, tx + 3, y + 9, open ? ACCENT : hovered ? TEXT : DIM);
		String number = Long.toString(count);
		g.text(font, number, tx + 7 - font.width(number) / 2, y + 23, count > 0 ? NEW : DIM, false);
		hovers.add(new Hover(tx, y, 12, 40, List.of(Component.literal("Goals").withColor(TEXT),
				Component.literal(count + " open").withColor(DIM)), () -> goalsToggle.accept(!open)));
	}

	/** Adds {@code text} to tooltip lines, wrapped to a readable width. */
	private static void wrapInto(List<Component> lines, String text, int color) {
		if (text == null || text.isEmpty()) return;
		for (FormattedText line : font().getSplitter().splitLines(text, 200, Style.EMPTY)) {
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

	/**
	 * The goals list in a box: a header with the open count (and a close x when {@code closable}), then every goal,
	 * open ones first, scrolling with the wheel. Hovering shows a goal in full; clicking an open one fills the request.
	 */
	public void drawGoals(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY, boolean closable) {
		drawGoals(g, x, y, w, h, mouseX, mouseY, closable, true);
	}

	/** {@code header} false leaves out the title row and rule (the screen names the list itself). */
	public void drawGoals(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY, boolean closable,
			boolean header) {
		Font font = font();
		List<CraftPanel.Goal> goals = sortedGoals();
		long open = goals.stream().filter(goal -> !goal.made()).count();
		if (header) {
			g.text(font, "Goals", x + 8, y + 7, TEXT, true);
			String count = open + " open";
			g.text(font, count, x + w - (closable ? 18 : 8) - font.width(count), y + 7, FAINT, false);
			hline(g, x + 8, x + w - 8, y + 18, RING);
		}
		if (closable) {
			boolean closeHovered = mouseX >= x + w - 14 && mouseY >= y + 5 && mouseX < x + w - 6 && mouseY < y + 15;
			g.text(font, "x", x + w - 12, y + 6, closeHovered ? TEXT : FAINT, false);
			hovers.add(new Hover(x + w - 14, y + 5, 8, 10, List.of(), () -> goalsToggle.accept(false)));
		}
		int top = y + 23;
		int bottom = y + h - 6;
		int content = 0;
		for (CraftPanel.Goal goal : goals) content += goalHeight(goal, w) + 2;
		goalsMax = Math.max(0, content - (bottom - top));
		goalsScroll = Math.min(goalsScroll, goalsMax);
		goalsArea = new int[] {x, top, w, bottom - top};
		if (goals.isEmpty()) g.text(font, "None yet", x + 8, top, FAINT, false);
		g.enableScissor(x + 2, top, x + w - 2, bottom);
		int gy = top - goalsScroll;
		for (CraftPanel.Goal goal : goals) {
			List<FormattedCharSequence> description = StationStyle.wrap(font, goal.description(), w - 24, 2);
			int height = goalHeight(goal, w);
			boolean hovered = mouseX >= x + 4 && mouseY >= gy - 2 && mouseX < x + w - 4 && mouseY < gy + height - 2
					&& mouseY >= top && mouseY < bottom;
			if (hovered) g.fill(x + 4, gy - 2, x + w - 4, gy + height - 3, 0x18FFFFFF);
			int color = goal.made() ? OK : goal.mine() ? NEW : TEXT;
			g.fill(x + 8, gy + 3, x + 10, gy + 5, color);
			g.text(font, StationStyle.fit(font, goal.name(), w - 24), x + 13, gy, color, true);
			int ly = gy + 10;
			for (FormattedCharSequence line : description) {
				g.text(font, line, x + 13, ly, DIM, false);
				ly += 9;
			}
			String where = goal.made() ? "Made" : goal.station().isEmpty() ? "" : "At: " + goal.station();
			g.text(font, StationStyle.fit(font, where, w - 24), x + 13, ly + 1, FAINT, false);
			if (hovered) {
				// The list cuts descriptions to two lines; the hover has all of it.
				List<Component> lines = new ArrayList<>();
				lines.add(Component.literal(goal.name()).withColor(color));
				wrapInto(lines, goal.description(), DIM);
				if (!goal.station().isEmpty() && !goal.made()) wrapInto(lines, "At: " + goal.station(), FAINT);
				if (!goal.neededFor().isEmpty()) wrapInto(lines, "Unlocks " + String.join(", ", goal.neededFor()), DIM);
				if (goal.made()) lines.add(Component.literal("Made").withColor(OK));
				hovers.add(new Hover(x + 4, Math.max(top, gy - 2), w - 8, height, lines, goal.made() ? null : () -> {
					if (request == null) return;
					request.setValue(goal.name());
					screen.setFocused(request);
					request.setFocused(true);
				}));
			}
			gy += height + 2;
		}
		g.disableScissor();
		if (goalsMax > 0) scrollBar(g, x + w - 5, top, bottom, content, goalsScroll, goalsMax);
	}

	private static int goalHeight(CraftPanel.Goal goal, int w) {
		return 10 + StationStyle.wrap(font(), goal.description(), w - 24, 2).size() * 9 + 11;
	}

	private static List<CraftPanel.Goal> sortedGoals() {
		List<CraftPanel.Goal> goals = new ArrayList<>(CraftPanel.goals());
		goals.sort((a, b) -> {
			if (a.made() != b.made()) return a.made() ? 1 : -1;
			if (a.mine() != b.mine()) return a.mine() ? -1 : 1;
			return 0;
		});
		return goals;
	}

	private static CraftPanel.Goal goal(String id) {
		if (id == null) return null;
		for (CraftPanel.Goal goal : CraftPanel.goals()) if (id.equals(goal.id())) return goal;
		return null;
	}

	static String dots(String text, int max) {
		int n = (int) ((System.currentTimeMillis() / 400) % (max + 1));
		return text + ".".repeat(n);
	}

	/** The tooltip of whatever part is under the mouse. */
	public void tooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		for (Hover hover : hovers) {
			if (!hover.lines().isEmpty() && hover.contains(mouseX, mouseY)) {
				g.setComponentTooltipForNextFrame(font(), hover.lines(), mouseX, mouseY);
				return;
			}
		}
	}

	// ---- input --------------------------------------------------------------------------------------------------

	/** A left click on a part (Make, the goals tab, a goal); true when used. */
	public boolean click(double mx, double my, int button) {
		if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
		for (Hover hover : hovers) {
			if (hover.click() != null && hover.contains(mx, my)) {
				hover.click().run();
				return true;
			}
		}
		return false;
	}

	/** Scrolls the card or the goals list under the mouse; true when used. */
	public boolean scroll(double x, double y, double scrollY) {
		if (inside(goalsArea, x, y)) {
			goalsScroll = Math.max(0, Math.min(goalsMax, goalsScroll - (int) (scrollY * 12)));
			return true;
		}
		if (cardMax > 0 && inside(cardArea, x, y)) {
			cardScroll = Math.max(0, Math.min(cardMax, cardScroll - (int) (scrollY * 9)));
			return true;
		}
		return false;
	}

	private static boolean inside(int[] area, double x, double y) {
		return area != null && x >= area[0] && y >= area[1] && x < area[0] + area[2] && y < area[1] + area[3];
	}

	/**
	 * Keys while the request box has focus: Enter asks (Make when it can), Escape falls through (closes the screen),
	 * everything else types. True when used.
	 */
	public boolean key(KeyEvent event) {
		if (request == null || !request.isFocused()) return false;
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			submit();
			return true;
		}
		if (event.key() == InputConstants.KEY_ESCAPE) return false;
		request.keyPressed(event);
		return true;
	}

	/** Whether the request box has text: Make then asks the judge even with an empty grid. */
	public boolean typed() {
		return request != null && !request.getValue().isBlank();
	}

	/** Enter: exactly what Make does (the typed request travels with it), empty grid included. */
	public void submit() {
		if (menu == null) return;
		String text = request == null ? "" : request.getValue().trim();
		CraftPanel.draft(menu, text);
		if (recipeState() != AiRecipeMenuAccess.GENERATING) make();
	}

	/** Make Recipe; the request draft travels with it. */
	public void make() {
		if (menu == null) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gameMode != null) {
			minecraft.gameMode.handleInventoryButtonClick(menu.containerId, AiRecipeMenuAccess.MAKE_RECIPE_BUTTON_ID);
		}
	}
}
