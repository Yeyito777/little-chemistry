package com.yeyito.littlechemistry.client.ui;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Sample panel data for screenshots and layout checks, on only with {@code -Dlittlechemistry.uiSample=<name>}
 * (refused, cranking, powered, goals, or file); real sources come first.
 */
final class CraftPanelSamples implements CraftPanel.Source {
	private final String fixed;
	private String sample = "";
	private long readAt;
	private long crankStarted = -1;
	private double crankDone;

	private CraftPanelSamples(String sample) {
		this.fixed = sample;
	}

	/** {@code file}: the sample named in config/little-chemistry/ui-sample.txt, re-read each second. */
	private String sample() {
		if (!fixed.equals("file")) return fixed;
		long now = System.currentTimeMillis();
		if (now - readAt > 1000) {
			readAt = now;
			try {
				sample = java.nio.file.Files.readString(java.nio.file.Path.of("config/little-chemistry/ui-sample.txt")).trim();
			} catch (java.io.IOException missing) {
				sample = "";
			}
		}
		return sample;
	}

	static void installIfAsked() {
		String sample = System.getProperty("littlechemistry.uiSample");
		if (sample != null && !sample.isBlank()) CraftPanel.addSource(new CraftPanelSamples(sample.trim()));
	}

	@Override
	public CraftPanel.Verdict verdict(AbstractContainerMenu menu) {
		return switch (sample()) {
			case "refused" -> new CraftPanel.Verdict(CraftPanel.VerdictState.REFUSED, "coke", "Can't make it here",
					"Coke is coal baked without air for hours. Bare hands and a table cannot do that.", List.of(
					new CraftPanel.Need(CraftPanel.NeedKind.STATION, "Coke Oven", false, ItemStack.EMPTY, "coke_oven"),
					new CraftPanel.Need(CraftPanel.NeedKind.INGREDIENT, "Coal x4", true, new ItemStack(Items.COAL), null)));
			case "long" -> new CraftPanel.Verdict(CraftPanel.VerdictState.REFUSED, "steam engine", "Not yet",
					"A steam engine needs a boiler that holds pressure, a piston bored true, and a flywheel heavy enough "
							+ "to carry it between strokes. Iron plates riveted by hand leak; you need a press to seal "
							+ "them, and the press itself has to be built first.", List.of(
					new CraftPanel.Need(CraftPanel.NeedKind.STATION, "Plate Press", false, ItemStack.EMPTY, "plate_press"),
					new CraftPanel.Need(CraftPanel.NeedKind.INGREDIENT, "Boiler Shell", false, ItemStack.EMPTY, null),
					new CraftPanel.Need(CraftPanel.NeedKind.INGREDIENT, "Iron Ingot x8", true,
							new ItemStack(Items.IRON_INGOT), null),
					new CraftPanel.Need(CraftPanel.NeedKind.TIER, "A tier 2 station", true, ItemStack.EMPTY, null)));
			case "cranking" -> new CraftPanel.Verdict(CraftPanel.VerdictState.GRANTED, "iron saw blade", "Iron Saw Blade",
					"A toothed iron strip, filed to an edge on the table.", List.of());
			case "powered" -> new CraftPanel.Verdict(CraftPanel.VerdictState.BUILDING, "", "",
					"Something new is being made from these.", List.of());
			case "goals" -> new CraftPanel.Verdict(CraftPanel.VerdictState.REFUSED, "time stop wand", "Missing pieces",
					"Stopping time needs a resonator tuned to it; a clock alone only counts it.", List.of(
					new CraftPanel.Need(CraftPanel.NeedKind.INGREDIENT, "Time Stop Resonator", false, ItemStack.EMPTY,
							"time_stop_resonator"),
					new CraftPanel.Need(CraftPanel.NeedKind.TIER, "A tier 3 station", true, ItemStack.EMPTY, null)));
			default -> null;
		};
	}

	@Override
	public List<CraftPanel.Goal> goals() {
		if (verdict(null) == null) return null;
		return List.of(
				new CraftPanel.Goal("time_stop_resonator", "Time Stop Resonator",
						"A crystal that rings at the frequency of a still second, tuned with a stopped clock.",
						"Arcane Bench", false, true, ItemStack.EMPTY, List.of("Time Stop Wand")),
				new CraftPanel.Goal("coke_oven", "Coke Oven", "A brick oven that bakes coal without air.",
						"Crafting Table", false, false, ItemStack.EMPTY, List.of("Coke")),
				new CraftPanel.Goal("iron_saw", "Iron Saw", "A saw for cutting planks and bars.", "Crafting Table",
						true, true, new ItemStack(Items.IRON_INGOT), List.of()));
	}

	@Override
	public CraftPanel.Work work(AbstractContainerMenu menu) {
		if (verdict(null) == null) return null;
		return switch (sample()) {
			case "powered" -> new CraftPanel.Work(CraftPanel.WorkMode.POWERED, 2, 4, 3, 0.2,
					CraftPanel.WorkState.NO_POWER, -1, 0, true);
			default -> {
				double progress = crankDone;
				if (crankStarted >= 0) progress += (System.currentTimeMillis() - crankStarted) / 4000.0;
				progress = Math.min(1, progress);
				yield new CraftPanel.Work(CraftPanel.WorkMode.MANUAL, 0, 2, 1, sample().equals("cranking")
						? Math.max(progress, 0.55) : progress, progress >= 1 ? CraftPanel.WorkState.DONE
						: CraftPanel.WorkState.WAITING_FOR_WORK, -1, 0, false);
			}
		};
	}

	@Override
	public void crank(AbstractContainerMenu menu, boolean held) {
		if (held) {
			crankStarted = System.currentTimeMillis();
		} else if (crankStarted >= 0) {
			crankDone += (System.currentTimeMillis() - crankStarted) / 4000.0;
			crankStarted = -1;
		}
	}

	@Override
	public boolean acceptsRequests() {
		return true;
	}
}
