package com.yeyito.littlechemistry.client.ui;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What the station screens draw, independent of where it comes from: the judge's verdict on the current grid and
 * request, the world's goals, and the station's work. Sources ({@link Source}) adapt the judge's and the stations'
 * synced data; with none installed every part is simply absent.
 */
public final class CraftPanel {
	private CraftPanel() {
	}

	public enum VerdictState { IDLE, JUDGING, GRANTED, BUILDING, REFUSED, READY, FAILED }

	public enum NeedKind { INGREDIENT, STATION, TIER, OTHER }

	/** One thing the judge says is missing; {@code exists} false means it is not invented yet (a new goal). */
	public record Need(NeedKind kind, String label, boolean exists, ItemStack icon, String goalId, String description) {
		public Need(NeedKind kind, String label, boolean exists, ItemStack icon, String goalId) {
			this(kind, label, exists, icon, goalId, "");
		}

		public Need {
			label = label == null ? "" : label;
			description = description == null ? "" : description;
			icon = icon == null ? ItemStack.EMPTY : icon;
		}
	}

	public record Verdict(VerdictState state, String request, String headline, String reason, List<Need> needs) {
		public Verdict {
			request = request == null ? "" : request;
			headline = headline == null ? "" : headline;
			reason = reason == null ? "" : reason;
			needs = needs == null ? List.of() : List.copyOf(needs);
		}
	}

	public record Goal(String id, String name, String description, String station, boolean made, boolean mine,
			ItemStack icon, List<String> neededFor) {
		public Goal {
			name = name == null ? "" : name;
			description = description == null ? "" : description;
			station = station == null ? "" : station;
			icon = icon == null ? ItemStack.EMPTY : icon;
			neededFor = neededFor == null ? List.of() : List.copyOf(neededFor);
		}
	}

	public enum WorkMode { MANUAL, POWERED, AUTOMATED }

	public enum WorkState { IDLE, WAITING_FOR_WORK, WORKING, NO_POWER, DONE, OVER_CAP }

	/** A station's work right now; progress and charge are 0..1, depthCap the crafting steps from basics it
	 * reaches (-1 for no limit). */
	public record Work(WorkMode mode, int tier, int depthCap, int outputDepth, double progress, WorkState state,
			int requiredTier, double charge, boolean hasCharge) {
	}

	/** Supplies the panel's data; any method may return null (nothing to show). */
	public interface Source {
		default Verdict verdict(AbstractContainerMenu menu) { return null; }

		default List<Goal> goals() { return null; }

		default Work work(AbstractContainerMenu menu) { return null; }

		/** Sends the request text for this menu now (on Enter). */
		default void sendRequest(AbstractContainerMenu menu, String text) {}

		/** The request text as the player edits it; the source sends it along with Make Recipe. */
		default void draft(AbstractContainerMenu menu, String text) {}

		/** Starts or stops the hand crank. */
		default void crank(AbstractContainerMenu menu, boolean held) {}

		/** Whether this source has a request box to offer (the judge is installed). */
		default boolean acceptsRequests() { return false; }
	}

	private static final List<Source> SOURCES = new ArrayList<>();

	public static void addSource(Source source) {
		SOURCES.add(source);
	}

	/** A judge view as a verdict, for screens that are not menus (the bench wish). */
	public static Verdict fromJudge(com.yeyito.littlechemistry.crafting.judge.JudgeView view) {
		return JudgeSource.verdict(view);
	}

	public static Verdict verdict(AbstractContainerMenu menu) {
		for (Source source : SOURCES) {
			Verdict verdict = source.verdict(menu);
			if (verdict != null) return verdict;
		}
		return null;
	}

	public static List<Goal> goals() {
		for (Source source : SOURCES) {
			List<Goal> goals = source.goals();
			if (goals != null) return goals;
		}
		return List.of();
	}

	public static Work work(AbstractContainerMenu menu) {
		for (Source source : SOURCES) {
			Work work = source.work(menu);
			if (work != null) return work;
		}
		return null;
	}

	public static boolean acceptsRequests() {
		for (Source source : SOURCES) if (source.acceptsRequests()) return true;
		return false;
	}

	public static void sendRequest(AbstractContainerMenu menu, String text) {
		for (Source source : SOURCES) source.sendRequest(menu, text);
	}

	public static void draft(AbstractContainerMenu menu, String text) {
		for (Source source : SOURCES) source.draft(menu, text);
	}

	public static void crank(AbstractContainerMenu menu, boolean held) {
		for (Source source : SOURCES) source.crank(menu, held);
	}
}
