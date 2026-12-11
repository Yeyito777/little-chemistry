package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.ProgressionArt;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.progression.DynamicAdvancement;
import com.yeyito.littlechemistry.progression.DynamicLoot;
import com.yeyito.littlechemistry.progression.DynamicObjective;
import com.yeyito.littlechemistry.progression.DynamicProfession;
import com.yeyito.littlechemistry.progression.DynamicProgressionSpec;
import com.yeyito.littlechemistry.progression.DynamicQuest;
import com.yeyito.littlechemistry.progression.DynamicReward;
import com.yeyito.littlechemistry.progression.DynamicTrade;
import com.yeyito.littlechemistry.progression.ProgressionDescriptions;
import com.yeyito.littlechemistry.progression.ProgressionRobe;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Preview of a progression spec as the game shows it: merchant-screen trade rows, the advancement toast and the
 * advancement's place in its tab, the quest-log page of every quest, a loot summary, and the invented profession's robe.
 */
public final class ProgressionPreview {
	static final String OWNER = "this_result";
	private static final int SLOT = 0xFF8B8B8B;
	private static final int GUI = 0xFFC6C6C6;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GOLD = 0xFFFFC94A;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int GREEN = 0xFF80FF40;
	private static final int PURPLE = 0xFFFF88FF;
	private static final int YELLOW = 0xFFFFFF55;

	private ProgressionPreview() {
	}

	static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		return write(content, directory, true);
	}

	static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory, boolean quests)
			throws IOException {
		DynamicProgressionSpec spec = content.progression();
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		if (spec == null) return sheets;
		Icons icons = new Icons(content);
		if (!spec.trades().isEmpty() || spec.profession() != null) {
			trades(spec, icons).writePng(directory.resolve("progression-trades.png"));
			sheets.add(new ContentPreview.Sheet("progression-trades.png", "each trade as a merchant-screen row (cost, "
					+ "optional second cost, arrow, result with counts) labelled with profession and level"
					+ (spec.profession() != null ? ", and the invented profession's robe on the villager texture layout" : "")));
		}
		if (!spec.advancements().isEmpty()) {
			advancements(spec, icons).writePng(directory.resolve("progression-advancements.png"));
			sheets.add(new ContentPreview.Sheet("progression-advancements.png", "the toast each advancement pops when "
					+ "earned, and the nodes as the Advancements screen links them to their parents (square task, rounded "
					+ "goal, spiked challenge)"));
		}
		if (quests && !spec.quests().isEmpty()) {
			quests(spec, icons).writePng(directory.resolve("progression-quests.png"));
			sheets.add(new ContentPreview.Sheet("progression-quests.png", "the Quest Log page of every quest: title, "
					+ "how it starts, objective lines with empty progress bars, and rewards"));
		}
		if (!spec.loot().isEmpty()) {
			loot(spec, icons).writePng(directory.resolve("progression-loot.png"));
			sheets.add(new ContentPreview.Sheet("progression-loot.png", "every loot entry: table, item, count, and "
					+ "the chance per roll (or the replacing share of single-pick tables)"));
		}
		return sheets;
	}

	/** Item icons: this result's own texture for self, catalog textures for other inventions, installed vanilla art. */
	private static final class Icons {
		private final GeneratedContentSpec content;
		private final Map<String, PreviewTexture> cache = new HashMap<>();

		Icons(GeneratedContentSpec content) {
			this.content = content;
		}

		@Nullable PreviewTexture get(String reference) {
			return cache.computeIfAbsent(reference, this::load);
		}

		private @Nullable PreviewTexture load(String reference) {
			if (reference.equals("self")) return content.texture() == null ? null : ContentPreviewMeshes.texture("self", content.texture());
			if (reference.startsWith("content:")) {
				DynamicContentDefinition definition = DynamicContentCatalog.find(reference.substring("content:".length()));
				return definition == null || definition.texture() == null ? null
						: ContentPreviewMeshes.texture(definition.name(), definition.texture());
			}
			int[] pixels = ProgressionArt.item(reference);
			return pixels == null ? null : new PreviewTexture(reference, 16, 16, pixels);
		}
	}

	private static void icon(PreviewImage image, Icons icons, String reference, int count, int x, int y, int scale) {
		image.fill(x, y, 18 * scale, 18 * scale, SLOT);
		PreviewTexture texture = icons.get(reference);
		if (texture != null) {
			PreviewTexture fitted = texture.width() == 16 && texture.height() == 16 ? texture : fit(texture);
			image.texture(fitted, x + scale, y + scale, scale, false);
		} else {
			image.text(short3(reference), x + 3, y + 7 * scale / 2, WHITE);
		}
		if (count > 1) {
			String text = Integer.toString(count);
			image.text(text, x + 18 * scale - PreviewImage.textWidth(text) - 2, y + 18 * scale - 12, WHITE);
		}
	}

	private static PreviewTexture fit(PreviewTexture texture) {
		int[] pixels = new int[256];
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
			pixels[y * 16 + x] = texture.argb()[(y * texture.height() / 16) * texture.width() + x * texture.width() / 16];
		}
		return new PreviewTexture(texture.id() + "_16", 16, 16, pixels);
	}

	private static String short3(String reference) {
		String path = reference.substring(reference.indexOf(':') + 1);
		return path.substring(0, Math.min(3, path.length())).toUpperCase(Locale.ROOT);
	}

	static String upper(String text) {
		return text.toUpperCase(Locale.ROOT);
	}

	static String profession(String profession) {
		if (profession.equals("self")) return "THIS PROFESSION";
		if (profession.equals(DynamicTrade.WANDERING_TRADER)) return "WANDERING TRADER";
		return upper(profession.substring(profession.indexOf(':') + 1).replace('_', ' '));
	}

	private static PreviewImage trades(DynamicProgressionSpec spec, Icons icons) {
		int scale = 2;
		int rowHeight = 18 * scale + 12;
		int width = 820;
		int robeHeight = spec.profession() == null ? 0 : 64 * 3 + 40;
		PreviewImage image = new PreviewImage(width, 40 + spec.trades().size() * rowHeight + robeHeight, GUI);
		image.label("TRADES", 8, 8);
		int y = 34;
		String[] levels = {"NOVICE", "APPRENTICE", "JOURNEYMAN", "EXPERT", "MASTER"};
		for (DynamicTrade trade : spec.trades()) {
			int x = 8;
			icon(image, icons, trade.cost(), trade.costCount(), x, y, scale);
			x += 18 * scale + 6;
			if (!trade.costB().isEmpty()) icon(image, icons, trade.costB(), trade.costBCount(), x, y, scale);
			x += 18 * scale + 12;
			for (int i = 0; i < 10; i++) image.fill(x + i, y + 18 * scale / 2 - (10 - i) / 2, 1, 10 - i, 0xFF505050);
			x += 22;
			icon(image, icons, trade.result(), trade.resultCount(), x, y, scale);
			x += 18 * scale + 16;
			image.text(profession(trade.profession()) + "  " + (trade.wandering() ? "CHANCE " + Math.round(trade.chance() * 100)
					: "L" + trade.level() + " " + levels[trade.level() - 1]), x, y + 4, 0xFF3F3F3F);
			image.text("USES " + trade.maxUses() + "  XP " + trade.xp() + "  PRICE X" + trade.priceMultiplier(), x, y + 20, 0xFF3F3F3F);
			y += rowHeight;
		}
		DynamicProfession profession = spec.profession();
		if (profession != null) {
			image.text(upper(profession.name()) + " ROBE  (JOB SITE " + upper(profession.workstation()) + ")", 8, y + 6, 0xFF3F3F3F);
			int[] robe = ProgressionRobe.paint(profession.robeColor(), profession.trimColor());
			image.texture(new PreviewTexture("robe", 64, 64, robe), 8, y + 26, 3, true);
		}
		return image;
	}

	private static PreviewImage advancements(DynamicProgressionSpec spec, Icons icons) {
		List<DynamicAdvancement> list = spec.advancements();
		int toastWidth = 320;
		int toastHeight = 64;
		int treeHeight = 60 + list.size() * 70;
		PreviewImage image = new PreviewImage(Math.max(860, toastWidth * 2 + 40), 30 + list.size() * (toastHeight + 10) + treeHeight, 0xFF303030);
		image.label("TOASTS", 8, 8);
		int y = 30;
		for (DynamicAdvancement advancement : list) {
			image.fill(8, y, toastWidth, toastHeight, 0xFF1E1E1E);
			image.fill(8, y, toastWidth, 2, 0xFF5A5A5A);
			image.fill(8, y + toastHeight - 2, toastWidth, 2, 0xFF5A5A5A);
			PreviewTexture texture = icons.get(advancement.icon());
			if (texture != null) image.texture(texture.width() == 16 ? texture : fit(texture), 16, y + 16, 2, false);
			String header = switch (advancement.frame()) {
				case TASK -> "ADVANCEMENT MADE";
				case GOAL -> "GOAL REACHED";
				case CHALLENGE -> "CHALLENGE COMPLETE";
			};
			image.text(header, 56, y + 14, advancement.frame() == com.yeyito.littlechemistry.progression.DynamicAdvancementFrame.CHALLENGE ? PURPLE : YELLOW);
			image.text(upper(advancement.title()), 56, y + 36, WHITE);
			String rewards = advancement.xp() > 0 ? "+" + advancement.xp() + " XP" : "";
			for (DynamicReward reward : advancement.rewards()) rewards += (rewards.isEmpty() ? "" : " ") + reward.count() + " " + upper(shortName(reward.item()));
			image.text(advancement.trigger() == null ? "GRANTED BY CODE" : upper(ProgressionDescriptions.objective(advancement.trigger(), OWNER)),
					toastWidth + 24, y + 14, GRAY);
			if (!rewards.isEmpty()) image.text("REWARD " + rewards, toastWidth + 24, y + 36, GREEN);
			y += toastHeight + 10;
		}
		image.label("TAB", 8, y + 4);
		y += 30;
		Map<String, Integer> depth = new HashMap<>();
		Map<String, int[]> placed = new HashMap<>();
		int row = 0;
		for (DynamicAdvancement advancement : list) {
			int d = depthOf(advancement, list, depth);
			int nodeX = 40 + (d + 1) * 150;
			int nodeY = y + row * 70;
			int[] parentAt = advancement.tab() ? null : placed.get(advancement.parent());
			if (!advancement.tab() && parentAt == null) {
				image.fill(16, nodeY, 140, 40, 0xFF4A4A4A);
				image.text(upper(shortName(advancement.parent())), 22, nodeY + 14, GRAY);
				parentAt = new int[] {156, nodeY + 20};
			}
			if (parentAt != null) {
				int midX = (parentAt[0] + nodeX) / 2;
				image.fill(parentAt[0], parentAt[1] - 1, Math.max(1, midX - parentAt[0]), 3, WHITE);
				image.fill(midX - 1, Math.min(parentAt[1], nodeY + 20) - 1, 3, Math.abs(nodeY + 20 - parentAt[1]) + 3, WHITE);
				image.fill(midX, nodeY + 19, nodeX - midX, 3, WHITE);
			}
			frame(image, advancement, nodeX, nodeY);
			PreviewTexture texture = icons.get(advancement.icon());
			if (texture != null) image.texture(texture.width() == 16 ? texture : fit(texture), nodeX + 4, nodeY + 4, 2, false);
			image.text(upper(advancement.title()) + (advancement.tab() ? "  (NEW TAB " + upper(shortName(advancement.background())) + ")" : ""),
					nodeX + 48, nodeY + 14, WHITE);
			placed.put(advancement.id(), new int[] {nodeX + 40, nodeY + 20});
			row++;
		}
		return image;
	}

	private static int depthOf(DynamicAdvancement advancement, List<DynamicAdvancement> list, Map<String, Integer> memo) {
		Integer known = memo.get(advancement.id());
		if (known != null) return known;
		int depth = 0;
		for (DynamicAdvancement candidate : list) {
			if (candidate.id().equals(advancement.parent())) {
				memo.put(advancement.id(), 0);
				depth = depthOf(candidate, list, memo) + 1;
			}
		}
		memo.put(advancement.id(), depth);
		return depth;
	}

	private static void frame(PreviewImage image, DynamicAdvancement advancement, int x, int y) {
		int color = switch (advancement.frame()) {
			case TASK -> 0xFFD8C27A;
			case GOAL -> 0xFF7AB8D8;
			case CHALLENGE -> 0xFFB06AD8;
		};
		image.fill(x, y, 40, 40, color);
		image.fill(x + 3, y + 3, 34, 34, 0xFF2A2A2A);
		switch (advancement.frame()) {
			case GOAL -> {
				image.fill(x, y, 5, 5, 0xFF303030);
				image.fill(x + 35, y, 5, 5, 0xFF303030);
				image.fill(x, y + 35, 5, 5, 0xFF303030);
				image.fill(x + 35, y + 35, 5, 5, 0xFF303030);
			}
			case CHALLENGE -> {
				image.fill(x - 4, y + 16, 4, 8, color);
				image.fill(x + 40, y + 16, 4, 8, color);
				image.fill(x + 16, y - 4, 8, 4, color);
				image.fill(x + 16, y + 40, 8, 4, color);
			}
			default -> { }
		}
	}

	private static String shortName(String reference) {
		String path = reference.substring(reference.indexOf(':') + 1);
		return path.replace('_', ' ');
	}

	private static PreviewImage quests(DynamicProgressionSpec spec, Icons icons) {
		int lines = 0;
		for (DynamicQuest quest : spec.quests()) lines += 4 + quest.objectives().size() + wrap(quest.description(), 80).size();
		PreviewImage image = new PreviewImage(860, 40 + lines * 22 + spec.quests().size() * 20, 0xFF101418);
		image.label("QUEST LOG", 8, 8);
		int y = 36;
		for (DynamicQuest quest : spec.quests()) {
			image.fill(8, y - 4, 844, 2, 0xFF5A4A2A);
			PreviewTexture texture = icons.get(quest.icon());
			if (texture != null) image.texture(texture.width() == 16 ? texture : fit(texture), 12, y + 2, 2, false);
			image.text(upper(quest.title()), 52, y + 4, GOLD);
			String start = switch (quest.start()) {
				case AUTO -> quest.requires().isEmpty() ? "STARTS AT ONCE" : "STARTS AFTER " + upper(String.join(" ", quest.requires()));
				case OBTAIN -> "STARTS WHEN THE PLAYER GETS THIS ITEM";
				case CODE -> "STARTED BY CODE" + (quest.requires().isEmpty() ? "" : " AFTER " + upper(String.join(" ", quest.requires())));
			};
			image.text(start, 52, y + 22, GRAY);
			y += 44;
			for (String line : wrap(quest.description(), 80)) {
				image.text(upper(line), 16, y, 0xFFE6E6E6);
				y += 22;
			}
			for (DynamicObjective objective : quest.objectives()) {
				String text = "- " + upper(ProgressionDescriptions.objective(objective, OWNER));
				image.text(text, 16, y, 0xFFE6E6E6);
				String count = "0/" + objective.count();
				image.text(count, 840 - PreviewImage.textWidth(count), y, GRAY);
				image.fill(16, y + 13, 820, 3, 0xFF303030);
				y += 22;
			}
			int x = 16;
			image.text("REWARDS", x, y + 8, GRAY);
			x += PreviewImage.textWidth("REWARDS") + 12;
			for (DynamicReward reward : quest.rewards()) {
				icon(image, icons, reward.item(), reward.count(), x, y, 1);
				x += 24;
			}
			if (quest.xp() > 0) image.text("+" + quest.xp() + " XP", x + 4, y + 8, GREEN);
			if (!quest.advancement().isEmpty()) image.text("ADVANCEMENT " + upper(quest.advancement()), x + 120, y + 8, YELLOW);
			if (quest.consumeItems()) image.text("TAKES THE ITEMS", 600, y + 8, GRAY);
			y += 40;
		}
		return image;
	}

	private static List<String> wrap(String text, int width) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split("\\s+")) {
			if (word.isEmpty()) continue;
			if (line.length() + word.length() + 1 > width && !line.isEmpty()) {
				lines.add(line.toString());
				line.setLength(0);
			}
			if (!line.isEmpty()) line.append(' ');
			line.append(word);
		}
		if (!line.isEmpty()) lines.add(line.toString());
		return lines;
	}

	private static PreviewImage loot(DynamicProgressionSpec spec, Icons icons) {
		PreviewImage image = new PreviewImage(960, 40 + spec.loot().size() * 44, 0xFF202020);
		image.label("LOOT", 8, 8);
		int y = 34;
		for (DynamicLoot loot : spec.loot()) {
			icon(image, icons, loot.item(), loot.max(), 8, y, 2);
			boolean single = DynamicLoot.singlePick(loot.table().replace("*", ""));
			String odds = loot.weight() > 0 ? "WEIGHT " + loot.weight() + " AGAINST THE TABLE (REPLACES THE ROLL)"
					: Math.round(loot.chance() * 1000) / 10.0 + " PCT PER ROLL" + (single ? " (REPLACES THE ROLL)" : "");
			image.text(upper(loot.table()), 56, y + 4, WHITE);
			String conditions = (loot.playerOnly() ? " BY PLAYER" : "") + (loot.lootingBonus() > 0 ? " +" + loot.lootingBonus() + " PER LOOTING" : "")
					+ (loot.biomes().isEmpty() ? "" : " IN " + upper(String.join(" ", loot.biomes())));
			image.text(loot.min() + "-" + loot.max() + "  " + odds + conditions, 56, y + 22, GRAY);
			y += 44;
		}
		return image;
	}
}
