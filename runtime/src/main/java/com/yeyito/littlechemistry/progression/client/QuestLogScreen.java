package com.yeyito.littlechemistry.progression.client;

import com.yeyito.littlechemistry.network.QuestStatePayload;
import com.yeyito.littlechemistry.progression.DynamicObjective;
import com.yeyito.littlechemistry.progression.DynamicQuest;
import com.yeyito.littlechemistry.progression.DynamicReward;
import com.yeyito.littlechemistry.progression.ProgressionDescriptions;
import com.yeyito.littlechemistry.progression.ProgressionIndex;
import com.yeyito.littlechemistry.progression.ProgressionRefs;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The quest log: started quests on the left (active first, then completed), the selected quest on the right with its
 * description, objectives with progress bars, and rewards. Data is the synced quest state plus the quest definitions
 * from the client's catalog, so it updates live while open.
 */
public final class QuestLogScreen extends Screen {
	private static final int PANEL_WIDTH = 340;
	private static final int PANEL_HEIGHT = 210;
	private static final int LIST_WIDTH = 120;
	private static final int ROW = 20;
	private static final int BACKGROUND = 0xE0101418;
	private static final int BORDER = 0xFF5A4A2A;
	private static final int GOLD = 0xFFE8C062;
	private static final int TEXT = 0xFFE6E6E6;
	private static final int MUTED = 0xFF9A9A9A;
	private static final int DONE = 0xFF6BCB5B;
	private String selected;
	private int scroll;
	private List<Row> rows = List.of();

	/** {@code giver}: who gave a personal quest (empty for an invention's quests). */
	private record Row(ProgressionIndex.QuestEntry entry, QuestStatePayload.Entry state, String giver) {
	}

	public QuestLogScreen(String focus) {
		super(Component.literal("Quest Log"));
		this.selected = focus == null || focus.isEmpty() ? null : focus;
	}

	@Override
	protected void init() {
		refresh();
	}

	void refresh() {
		ProgressionIndex index = ProgressionIndex.current();
		List<Row> active = new ArrayList<>();
		List<Row> done = new ArrayList<>();
		for (ProgressionIndex.QuestEntry entry : index.quests().values()) {
			QuestStatePayload.Entry state = QuestClientState.quests().get(entry.key());
			if (state == null) continue;
			(state.complete() ? done : active).add(new Row(entry, state, ""));
		}
		for (var personal : QuestClientState.personal().entrySet()) {
			QuestStatePayload.Entry state = QuestClientState.quests().get(personal.getKey());
			if (state == null) continue;
			ProgressionIndex.QuestEntry entry = new ProgressionIndex.QuestEntry(personal.getKey(), "",
					personal.getValue().quest(), List.of());
			(state.complete() ? done : active).add(new Row(entry, state, personal.getValue().giver()));
		}
		List<Row> all = new ArrayList<>(active);
		all.addAll(done);
		rows = all;
		if (selected == null || rows.stream().noneMatch(row -> row.entry().key().equals(selected))) {
			selected = rows.isEmpty() ? null : rows.get(0).entry().key();
		}
	}

	private int left() {
		return (width - PANEL_WIDTH) / 2;
	}

	private int top() {
		return (height - PANEL_HEIGHT) / 2;
	}

	private int visibleRows() {
		return (PANEL_HEIGHT - 30) / ROW;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		int x = left();
		int y = top();
		graphics.fill(x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, BACKGROUND);
		graphics.outline(x, y, PANEL_WIDTH, PANEL_HEIGHT, BORDER);
		graphics.text(font, title, x + 8, y + 8, GOLD);
		graphics.verticalLine(x + LIST_WIDTH, y + 22, y + PANEL_HEIGHT - 6, BORDER);
		if (rows.isEmpty()) {
			graphics.centeredText(font, Component.literal("No quests yet"), x + PANEL_WIDTH / 2, y + PANEL_HEIGHT / 2, MUTED);
			return;
		}
		int visible = visibleRows();
		scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));
		for (int i = 0; i < visible && i + scroll < rows.size(); i++) {
			Row row = rows.get(i + scroll);
			int rowY = y + 24 + i * ROW;
			boolean isSelected = row.entry().key().equals(selected);
			boolean hover = mouseX >= x + 4 && mouseX < x + LIST_WIDTH - 2 && mouseY >= rowY && mouseY < rowY + ROW;
			if (isSelected || hover) graphics.fill(x + 3, rowY, x + LIST_WIDTH - 2, rowY + ROW - 1, isSelected ? 0x60E8C062 : 0x30FFFFFF);
			ItemStack icon = ProgressionRefs.stack(row.entry().quest().icon(), row.entry().owner(), 1);
			if (!icon.isEmpty()) graphics.item(icon, x + 5, rowY + 1);
			String name = font.plainSubstrByWidth(row.entry().quest().title(), LIST_WIDTH - (row.state().complete() ? 40 : 30));
			graphics.text(font, name, x + 24, rowY + 6, row.state().complete() ? MUTED : TEXT, false);
			if (row.state().complete()) graphics.text(font, "✔", x + LIST_WIDTH - 11, rowY + 6, DONE, false);
		}
		Row current = rows.stream().filter(row -> row.entry().key().equals(selected)).findFirst().orElse(null);
		if (current != null) details(graphics, current, x + LIST_WIDTH + 8, y + 24, PANEL_WIDTH - LIST_WIDTH - 16);
	}

	private void details(GuiGraphicsExtractor graphics, Row row, int x, int y, int width) {
		DynamicQuest quest = row.entry().quest();
		String owner = row.entry().owner();
		ItemStack icon = ProgressionRefs.stack(quest.icon(), owner, 1);
		if (!icon.isEmpty()) graphics.item(icon, x, y);
		graphics.text(font, quest.title(), x + 20, y + 4, row.state().complete() ? DONE : GOLD, false);
		y += 20;
		if (!row.giver().isEmpty()) {
			graphics.text(font, font.plainSubstrByWidth("From " + row.giver(), width), x, y, MUTED, false);
			y += 12;
		}
		if (!quest.description().isEmpty()) {
			for (FormattedCharSequence line : font.split(Component.literal(quest.description()), width)) {
				graphics.text(font, line, x, y, TEXT, false);
				y += 10;
				if (y > top() + PANEL_HEIGHT - 80) break;
			}
			y += 4;
		}
		int[] counts = row.state().counts();
		for (int index = 0; index < quest.objectives().size(); index++) {
			DynamicObjective objective = quest.objectives().get(index);
			int have = row.state().complete() ? objective.count() : index < counts.length ? counts[index] : 0;
			boolean met = have >= objective.count();
			String line = (met ? "✔ " : "• ") + ProgressionDescriptions.objective(objective, owner);
			graphics.text(font, font.plainSubstrByWidth(line, width - 40), x, y, met ? DONE : TEXT, false);
			graphics.text(font, have + "/" + objective.count(), x + width - font.width(have + "/" + objective.count()), y,
					met ? DONE : MUTED, false);
			int barWidth = width;
			graphics.fill(x, y + 10, x + barWidth, y + 12, 0xFF303030);
			graphics.fill(x, y + 10, x + (int) (barWidth * Math.min(1F, have / (float) objective.count())), y + 12,
					met ? DONE : GOLD);
			y += 16;
		}
		if (!quest.rewards().isEmpty() || quest.xp() > 0) {
			y += 2;
			graphics.text(font, "Rewards", x, y, MUTED, false);
			int rewardX = x + font.width("Rewards") + 6;
			for (DynamicReward reward : quest.rewards()) {
				ItemStack stack = ProgressionRefs.stack(reward.item(), owner, 1);
				if (stack.isEmpty()) continue;
				graphics.item(stack, rewardX, y - 4);
				if (reward.count() > 1) graphics.itemDecorations(font, stack, rewardX, y - 4, Integer.toString(reward.count()));
				rewardX += 20;
			}
			if (quest.xp() > 0) graphics.text(font, "+" + quest.xp() + " XP", rewardX + 2, y, 0xFF80FF20, false);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int x = left();
		int y = top();
		if (event.x() >= x + 3 && event.x() < x + LIST_WIDTH - 2) {
			int index = (int) ((event.y() - (y + 24)) / ROW);
			if (event.y() >= y + 24 && index >= 0 && index < visibleRows() && index + scroll < rows.size()) {
				selected = rows.get(index + scroll).entry().key();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll = Math.max(0, scroll - (int) Math.signum(scrollY));
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
