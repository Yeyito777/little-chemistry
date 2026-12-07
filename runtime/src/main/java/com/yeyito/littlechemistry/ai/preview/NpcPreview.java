package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.npc.DynamicNpcGift;
import com.yeyito.littlechemistry.npc.DynamicNpcSpec;
import com.yeyito.littlechemistry.npc.DynamicNpcStack;
import com.yeyito.littlechemistry.npc.DynamicNpcTrade;
import com.yeyito.littlechemistry.npc.NpcBrain;
import com.yeyito.littlechemistry.npc.NpcConfig;
import com.yeyito.littlechemistry.npc.NpcConversations;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code npc.png}: a persona card (the entity from the front, name, role, trades and gifts) beside a mock of the chat
 * screen players get; {@code npc-prompt.txt}: the exact character sheet the chat model receives.
 */
public final class NpcPreview {
	static final String SAMPLE_PLAYER = "Steve";
	private static final int WIDTH = 1000;
	private static final int CARD = 0xFF2A2D33;
	private static final int PANEL = 0xFF101418;
	private static final int BORDER = 0xFF5A4A2A;
	private static final int GOLD = 0xFFFFD27A;
	private static final int BLUE = 0xFFB8E0FF;
	private static final int GREY = 0xFF9AA0A6;
	private static final int WHITE = 0xFFF2EEE6;

	private NpcPreview() {
	}

	public static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		Path prompt = directory.resolve("npc-prompt.txt");
		DynamicNpcSpec npc = content.npc();
		if (npc == null) {
			Files.deleteIfExists(prompt);
			return List.of();
		}
		PreviewImage entity = content.entityModel() == null ? null : PreviewRenderer.sheet(
				ContentPreviewMeshes.entity(content.entityModel(), content.entity().width(), content.entity().height()),
				List.of(new PreviewRenderer.View("front", 0, 8)), 300, 1);
		List<NpcBrain.Quest> quests = NpcConversations.quests(content.progression());
		sheet(npc, quests, entity).writePng(directory.resolve("npc.png"));
		Files.writeString(prompt, promptFor(npc, quests), StandardCharsets.UTF_8);
		return List.of(
				new ContentPreview.Sheet("npc.png", "talking-NPC persona card (the entity from the front, name, role, "
						+ "trades, gifts, quests it gives, follow) and a mock of the chat screen a player opens with it: your greeting, a "
						+ "sample player line, the typing indicator and the trade rows with their Trade buttons. The font "
						+ "here is approximate (upper case); in game it is Minecraft's"),
				new ContentPreview.Sheet("npc-prompt.txt", "the exact character sheet the chat model gets (for a player "
						+ "named " + SAMPLE_PLAYER + " met for the first time); Read it to check the persona reads well"));
	}

	/** The system prompt a first conversation with {@link #SAMPLE_PLAYER} gets, with the current world summary. */
	public static String promptFor(DynamicNpcSpec npc) {
		return promptFor(npc, List.of());
	}

	public static String promptFor(DynamicNpcSpec npc, List<NpcBrain.Quest> quests) {
		NpcConfig config = NpcConfig.DEFAULTS;
		String world = npc.worldKnowledge() ? NpcConversations.worldSummary(config.worldSummaryEntries()) : "";
		return NpcBrain.systemPrompt(npc, quests, SAMPLE_PLAYER, "", world, config.maxReplyChars()) + "\n";
	}

	static PreviewImage sheet(DynamicNpcSpec npc, PreviewImage entity) {
		return sheet(npc, List.of(), entity);
	}

	static PreviewImage sheet(DynamicNpcSpec npc, List<NpcBrain.Quest> quests, PreviewImage entity) {
		List<String> card = new ArrayList<>();
		card.add("ROLE: " + npc.role());
		card.add("FOLLOWS: " + (npc.follow() ? "YES" : "NO") + "   WORLD NEWS: " + (npc.worldKnowledge() ? "YES" : "NO"));
		card.add("");
		card.add("TRADES:" + (npc.trades().isEmpty() ? " NONE" : ""));
		// The preview font has no '>' or ',': "3 x FOR 1 y" reads the same.
		for (DynamicNpcTrade trade : npc.trades()) card.add(" " + trade.describe().replace(" -> ", " FOR "));
		card.add("GIFTS:" + (npc.gifts().isEmpty() ? " NONE" : ""));
		for (DynamicNpcGift gift : npc.gifts()) card.add(" " + gift.describe());
		if (!quests.isEmpty()) {
			card.add("QUESTS IT GIVES:");
			for (NpcBrain.Quest quest : quests) card.add(" " + quest.id() + ": " + quest.title());
		}
		int textWidth = WIDTH - 340;
		List<String> cardRows = wrap(card, textWidth);

		List<Object[]> chat = new ArrayList<>();
		chat.add(new Object[] {npc.name() + ": " + npc.greeting(), GOLD});
		chat.add(new Object[] {"YOU: HELLO THERE. WHAT DO YOU HAVE?", BLUE});
		chat.add(new Object[] {npc.name() + " IS TYPING...", GREY});
		List<Object[]> chatRows = new ArrayList<>();
		for (Object[] line : chat) {
			for (String row : wrap(List.of((String) line[0]), WIDTH - 60)) chatRows.add(new Object[] {row, line[1]});
		}
		int line = PreviewImage.labelHeight() + 4;
		int cardHeight = Math.max(320, 40 + (cardRows.size() + 2) * line);
		int offers = Math.min(3, npc.trades().size());
		int chatHeight = 60 + chatRows.size() * line + offers * 30 + 40;
		PreviewImage image = new PreviewImage(WIDTH, cardHeight + chatHeight + 30, 0xFF1C1E22);

		image.fill(10, 10, WIDTH - 20, cardHeight, CARD);
		if (entity != null) image.blit(entity, 20, 20 + (cardHeight - 20 - entity.height()) / 2);
		int x = 340;
		int y = 24;
		image.text(npc.name(), x, y, GOLD);
		y += line + 6;
		for (String row : cardRows) {
			image.text(row, x, y, row.startsWith(" ") ? WHITE : GREY);
			y += line;
		}

		int top = cardHeight + 30;
		image.fill(19, top - 1, WIDTH - 38 + 2, chatHeight + 2, BORDER);
		image.fill(20, top, WIDTH - 38, chatHeight, PANEL);
		image.text(npc.name(), 32, top + 10, GOLD);
		image.text(npc.role(), 40 + PreviewImage.textWidth(npc.name()), top + 10, GREY);
		image.fill(28, top + 28, WIDTH - 56, 2, BORDER);
		y = top + 38;
		for (Object[] row : chatRows) {
			image.text((String) row[0], 32, y, (Integer) row[1]);
			y += line;
		}
		y += 6;
		for (int index = 0; index < offers; index++) {
			DynamicNpcTrade trade = npc.trades().get(index);
			image.fill(28, y, WIDTH - 56, 26, 0xFF2C3036);
			image.text(stacks(trade.wants()) + " FOR " + stacks(trade.gives()), 36, y + 7, WHITE);
			image.fill(WIDTH - 120, y + 3, 84, 20, 0xFF6F6F6F);
			image.text("TRADE", WIDTH - 104, y + 7, WHITE);
			y += 30;
		}
		image.fill(28, y + 4, WIDTH - 160, 22, 0xFF000000);
		image.fill(WIDTH - 120, y + 4, 84, 22, 0xFF6F6F6F);
		image.text("SEND", WIDTH - 100, y + 9, WHITE);
		return image;
	}

	private static String stacks(List<DynamicNpcStack> stacks) {
		return String.join(" + ", stacks.stream().map(stack -> stack.count() + " "
				+ stack.item().replace("minecraft:", "").replace("little_chemistry:", "")).toList());
	}

	private static List<String> wrap(List<String> lines, int width) {
		int columns = Math.max(10, width / (4 * 2));
		List<String> rows = new ArrayList<>();
		for (String text : lines) {
			if (text.length() <= columns) {
				rows.add(text);
				continue;
			}
			String rest = text;
			while (rest.length() > columns) {
				int cut = rest.lastIndexOf(' ', columns);
				if (cut <= columns / 2) cut = columns;
				rows.add(rest.substring(0, cut));
				rest = "  " + rest.substring(cut).strip();
			}
			if (!rest.isBlank()) rows.add(rest);
		}
		return rows;
	}
}
