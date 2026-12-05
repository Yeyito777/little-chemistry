package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.List;

/**
 * A real advancement: it appears in the Advancements screen under {@code parent}, pops a toast (and a chat line) when
 * earned, and is granted when {@code trigger} is met (or when behavior calls {@code Progression.award}).
 *
 * <p>{@code parent}: a vanilla advancement ({@code minecraft:story/root}, {@code minecraft:adventure/kill_a_mob},
 * {@code minecraft:husbandry/plant_seed}, {@code minecraft:nether/root}, ...), another advancement of this spec by id,
 * or {@code content:<name>/<id>}. {@code asTab(background)} instead makes it the root of its own tab, drawn over a
 * tiled block texture such as {@code minecraft:block/amethyst_block}. {@code icon} is an item reference (default
 * {@code self}). Rewards: {@code withXp} experience points and {@code withReward} items.</p>
 */
public record DynamicAdvancement(String id, String title, String description, String icon, String parent,
		String background, DynamicAdvancementFrame frame, DynamicObjective trigger, int xp, List<DynamicReward> rewards,
		boolean secret, boolean toast, boolean announce) {
	public static final String DEFAULT_PARENT = "minecraft:story/root";

	public DynamicAdvancement {
		id = ProgressionText.id(id, "Advancement");
		title = ProgressionText.label(title, "Advancement '" + id + "' title", 40);
		description = ProgressionText.label(description, "Advancement '" + id + "' description", 120);
		icon = ProgressionText.reference(icon == null || icon.isBlank() ? "self" : icon, "Advancement icon", false);
		parent = parent == null ? "" : parent.strip();
		background = background == null ? "" : background.strip();
		if (parent.isEmpty() == background.isEmpty()) {
			ValidationProblems.report("Advancement '" + id + "' needs either a parent or asTab(background), not both");
		}
		if (!parent.isEmpty() && !ProgressionText.ID.matcher(parent).matches()
				&& !parent.matches("content:[a-z0-9_]+/[a-z][a-z0-9_]{0,31}") && !parent.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
			ValidationProblems.report("Advancement '" + id + "' parent '" + parent + "' must be a vanilla advancement id, "
					+ "an id of this spec, or content:<name>/<id>");
		}
		if (!background.isEmpty() && !background.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
			ValidationProblems.report("Advancement '" + id + "' background must be a texture id like minecraft:block/stone");
		}
		frame = frame == null ? DynamicAdvancementFrame.TASK : frame;
		ProgressionText.range(xp, 0, 10_000, "Advancement xp");
		rewards = rewards == null ? List.of() : List.copyOf(rewards);
		if (rewards.size() > 6) ValidationProblems.report("Advancement '" + id + "' has more than 6 item rewards");
	}

	/** A task under {@code minecraft:story/root} with this content as icon, granted only by code until {@link #when}. */
	public static DynamicAdvancement of(String id, String title, String description) {
		return new DynamicAdvancement(id, title, description, "self", DEFAULT_PARENT, "", DynamicAdvancementFrame.TASK,
				null, 0, List.of(), false, true, true);
	}

	public DynamicAdvancement withParent(String value) {
		return new DynamicAdvancement(id, title, description, icon, value, "", frame, trigger, xp, rewards, secret, toast, announce);
	}

	/** Makes it the root of its own advancement tab drawn over {@code backgroundTexture} (e.g. minecraft:block/calcite). */
	public DynamicAdvancement asTab(String backgroundTexture) {
		return new DynamicAdvancement(id, title, description, icon, "", backgroundTexture, frame, trigger, xp, rewards,
				secret, toast, announce);
	}

	public DynamicAdvancement withIcon(String item) {
		return new DynamicAdvancement(id, title, description, item, parent, background, frame, trigger, xp, rewards,
				secret, toast, announce);
	}

	public DynamicAdvancement withFrame(DynamicAdvancementFrame value) {
		return new DynamicAdvancement(id, title, description, icon, parent, background, value, trigger, xp, rewards,
				secret, toast, announce);
	}

	/** Granted automatically when the objective is met. */
	public DynamicAdvancement when(DynamicObjective objective) {
		return new DynamicAdvancement(id, title, description, icon, parent, background, frame, objective, xp, rewards,
				secret, toast, announce);
	}

	public DynamicAdvancement withXp(int points) {
		return new DynamicAdvancement(id, title, description, icon, parent, background, frame, trigger, points, rewards,
				secret, toast, announce);
	}

	public DynamicAdvancement withReward(String item, int count) {
		List<DynamicReward> next = new ArrayList<>(rewards);
		next.add(DynamicReward.of(item, count));
		return new DynamicAdvancement(id, title, description, icon, parent, background, frame, trigger, xp, next,
				secret, toast, announce);
	}

	/** Invisible in the screen until earned. */
	public DynamicAdvancement hidden() {
		return new DynamicAdvancement(id, title, description, icon, parent, background, frame, trigger, xp, rewards,
				true, toast, announce);
	}

	public DynamicAdvancement withoutToast() {
		return new DynamicAdvancement(id, title, description, icon, parent, background, frame, trigger, xp, rewards,
				secret, false, announce);
	}

	public DynamicAdvancement withoutChat() {
		return new DynamicAdvancement(id, title, description, icon, parent, background, frame, trigger, xp, rewards,
				secret, toast, false);
	}

	public boolean tab() {
		return !background.isEmpty();
	}
}
