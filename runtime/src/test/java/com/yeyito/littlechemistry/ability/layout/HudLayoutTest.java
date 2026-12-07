package com.yeyito.littlechemistry.ability.layout;

import com.yeyito.littlechemistry.ability.DynamicHudAnchor;
import com.yeyito.littlechemistry.ability.DynamicHudElement;
import com.yeyito.littlechemistry.ability.HudBinding;
import com.yeyito.littlechemistry.ability.HudPainter;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HudLayoutTest {
	// ---- anchoring and clamping ----

	@Test
	void placementAnchorsToTheNearestThirdAndKeepsItsEdgeDistance() {
		// Dropped near the top-right corner of a 480x270 GUI.
		HudPlacement placement = HudPlacement.of(new HudRect(400, 10, 60, 12), 480, 270, 1.0F, false);
		assertEquals(1, placement.h());
		assertEquals(-1, placement.v());
		assertEquals(-20, placement.dx(), "right edge 20 px from the screen's right edge");
		assertEquals(10, placement.dy());
		// Same spot on a wider screen (window resize / smaller GUI scale): still 20 px from the right edge.
		assertEquals(new HudRect(560, 10, 60, 12), placement.resolve(60, 12, 640, 360));
		// Round trip on the original screen.
		assertEquals(new HudRect(400, 10, 60, 12), placement.resolve(60, 12, 480, 270));
	}

	@Test
	void centredPlacementStaysCentred() {
		HudPlacement placement = HudPlacement.of(new HudRect(210, 120, 60, 10), 480, 270, 1.0F, false);
		assertEquals(0, placement.h());
		assertEquals(0, placement.v());
		HudRect wide = placement.resolve(60, 10, 640, 360);
		assertEquals(320, wide.centerX());
		assertEquals(180 + (125 - 135), wide.centerY());
	}

	@Test
	void bottomAnchoredFollowsTheBottomEdge() {
		HudPlacement placement = HudPlacement.of(new HudRect(4, 250, 40, 16), 480, 270, 1.0F, false);
		assertEquals(-1, placement.h());
		assertEquals(1, placement.v());
		assertEquals(new HudRect(4, 340, 40, 16), placement.resolve(40, 16, 480, 360));
	}

	@Test
	void resolveKeepsElementsOnScreen() {
		HudPlacement placement = new HudPlacement(true, -1, -1, 470, 300, 1.0F, false);
		HudRect box = placement.resolve(40, 20, 320, 240);
		assertEquals(280, box.x());
		assertEquals(220, box.y());
		HudPlacement negative = new HudPlacement(true, 1, 1, 50, 50, 1.0F, false);
		HudRect inside = negative.resolve(40, 20, 320, 240);
		assertEquals(new HudRect(280, 220, 40, 20), inside);
		// Bigger than the screen: top-left wins.
		HudPlacement huge = new HudPlacement(true, 0, 0, 0, 0, 4.0F, false);
		HudRect big = huge.resolve(200, 100, 320, 240);
		assertEquals(0, big.x());
		assertEquals(0, big.y());
	}

	@Test
	void scaleIsClampedAndSizesScale() {
		HudPlacement placement = new HudPlacement(true, -1, -1, 0, 0, 2.0F, false);
		assertEquals(new HudRect(0, 0, 120, 24), placement.resolve(60, 12, 480, 270));
		assertEquals(HudPlacement.MAX_SCALE, new HudPlacement(true, 0, 0, 0, 0, 99F, false).scale());
		assertEquals(HudPlacement.MIN_SCALE, new HudPlacement(true, 0, 0, 0, 0, 0.01F, false).scale());
		assertEquals(1.0F, new HudPlacement(true, 0, 0, 0, 0, Float.NaN, false).scale());
	}

	// ---- snapping ----

	@Test
	void snapsToScreenEdgesAndCentre() {
		HudSnap.Result edge = HudSnap.move(new HudRect(6, 100, 50, 10), 480, 270, List.of(), HudSnap.THRESHOLD, 0);
		assertEquals(HudSnap.EDGE, edge.x());
		assertEquals(HudSnap.EDGE, edge.guideX());
		HudSnap.Result right = HudSnap.move(new HudRect(480 - 50 - 7, 100, 50, 10), 480, 270, List.of(), HudSnap.THRESHOLD, 0);
		assertEquals(480 - 50 - HudSnap.EDGE, right.x());
		HudSnap.Result centre = HudSnap.move(new HudRect(217, 132, 50, 10), 480, 270, List.of(), HudSnap.THRESHOLD, 0);
		assertEquals(215, centre.x(), "centre line");
		assertEquals(240, centre.guideX());
		assertEquals(130, centre.y());
		assertEquals(135, centre.guideY());
	}

	@Test
	void snapsToOtherElementsAndStacksUnderThem() {
		HudRect other = new HudRect(100, 50, 80, 12);
		// Left edges align.
		HudSnap.Result aligned = HudSnap.move(new HudRect(102, 90, 60, 10), 480, 270, List.of(other), HudSnap.THRESHOLD, 0);
		assertEquals(100, aligned.x());
		// Just below the other one, with the gap.
		HudSnap.Result below = HudSnap.move(new HudRect(300, 66, 60, 10), 480, 270, List.of(other), HudSnap.THRESHOLD, 0);
		assertEquals(62 + HudSnap.GAP, below.y());
		// Far from everything: unchanged, no guides.
		HudSnap.Result free = HudSnap.move(new HudRect(300, 200, 61, 9), 480, 270, List.of(other), HudSnap.THRESHOLD, 0);
		assertEquals(300, free.x());
		assertEquals(200, free.y());
		assertEquals(HudSnap.NONE, free.guideX());
	}

	@Test
	void snapReportsTheElementItLinedUpWith() {
		List<HudRect> others = List.of(new HudRect(10, 10, 20, 10), new HudRect(400, 60, 70, 12));
		// Stacked right under the second box, right edges aligned.
		HudSnap.Result under = HudSnap.move(new HudRect(412, 75, 60, 10), 480, 270, others, HudSnap.THRESHOLD, 0);
		assertEquals(1, under.otherX());
		assertEquals(1, under.otherY());
		assertEquals(470 - 60, under.x());
		assertEquals(72 + HudSnap.GAP, under.y());
		// Anchored like the box it stacks under (top-right), it stays under it on a shorter screen.
		HudPlacement above = HudPlacement.of(others.get(1), 480, 270, 1.0F, false);
		HudPlacement below = HudPlacement.of(new HudRect(under.x(), under.y(), 60, 10), 480, 270, 1.0F, false,
				above.h(), above.v());
		HudRect a = above.resolve(70, 12, 427, 240);
		HudRect b = below.resolve(60, 10, 427, 240);
		assertEquals(a.bottom() + HudSnap.GAP, b.y());
		assertEquals(a.right(), b.right());
		// Screen edges report no element.
		assertEquals(-1, HudSnap.move(new HudRect(6, 100, 50, 10), 480, 270, others, HudSnap.THRESHOLD, 0).otherX());
	}

	@Test
	void gridRoundsWhenNothingElseSnaps() {
		HudSnap.Result grid = HudSnap.move(new HudRect(301, 203, 61, 9), 480, 270, List.of(), HudSnap.THRESHOLD, 8);
		assertEquals(304, grid.x());
		assertEquals(200, grid.y());
	}

	@Test
	void scaleSnapsToOneAndSteps() {
		assertEquals(1.0F, HudSnap.scale(1.04F));
		assertEquals(1.5F, HudSnap.scale(1.51F));
		assertEquals(HudPlacement.MIN_SCALE, HudSnap.scale(0.1F));
	}

	@Test
	void stackedBoxStepsPastPlacedOnes() {
		HudRect placed = new HudRect(100, 180, 80, 20);
		// Grows up from y=190: steps above the placed box.
		HudRect up = HudSnap.clear(new HudRect(120, 185, 40, 10), true, List.of(placed), 270);
		assertEquals(180 - HudSnap.GAP - 10, up.y());
		HudRect down = HudSnap.clear(new HudRect(120, 185, 40, 10), false, List.of(placed), 270);
		assertEquals(200 + HudSnap.GAP, down.y());
		// Clearing would leave the screen: keep the default spot.
		HudRect blocked = HudSnap.clear(new HudRect(0, 2, 40, 10), true, List.of(new HudRect(0, 0, 40, 20)), 270);
		assertEquals(2, blocked.y());
		// Not overlapping: unchanged.
		HudRect free = new HudRect(300, 10, 40, 10);
		assertSame(free, HudSnap.clear(free, true, List.of(placed), 270));
	}

	// ---- persistence and pruning ----

	@Test
	void storeRoundTripsPerServer() {
		HudLayoutStore store = new HudLayoutStore();
		store.setGrid(true);
		HudPlacement moved = new HudPlacement(true, 1, -1, -20, 10, 1.5F, false);
		store.set("server-a", HudLayoutStore.elementKey("coil_armor", 0, "bar"), moved);
		store.set("server-a", HudLayoutStore.ABILITY_BAR, HudPlacement.HIDDEN);
		store.set("server-b", HudLayoutStore.elementKey("coil_armor", 0, "bar"), moved.withHidden(true));
		HudLayoutStore read = HudLayoutStore.fromJson(store.toJson());
		assertTrue(read.grid());
		assertEquals(moved, read.get("server-a", "coil_armor#0:bar"));
		assertEquals(HudPlacement.HIDDEN, read.get("server-a", HudLayoutStore.ABILITY_BAR));
		assertTrue(read.get("server-b", "coil_armor#0:bar").hidden());
		assertNull(read.get("server-c", "coil_armor#0:bar"));
	}

	@Test
	void defaultPlacementsAreNotStoredAndResetsRemove() {
		HudLayoutStore store = new HudLayoutStore();
		store.set("s", "x#0:bar", HudPlacement.HIDDEN.withHidden(false));
		assertTrue(store.placements("s").isEmpty());
		store.set("s", "x#0:bar", HudPlacement.HIDDEN);
		assertTrue(store.reset("s", "x#0:bar"));
		assertFalse(store.reset("s", "x#0:bar"));
		store.set("s", "x#0:bar", HudPlacement.HIDDEN);
		assertTrue(store.resetAll("s"));
		assertTrue(store.placements("s").isEmpty());
	}

	@Test
	void pruneDropsDeletedContentButKeepsOwnParts() {
		HudLayoutStore store = new HudLayoutStore();
		HudPlacement moved = new HudPlacement(true, -1, -1, 4, 4, 1.0F, false);
		store.set("s", "coil_armor#0:bar", moved);
		store.set("s", "coil_armor#1:text", moved);
		store.set("s", "magnet#0:bar", moved);
		store.set("s", HudLayoutStore.ABILITY_BAR, moved);
		store.set("other", "magnet#0:bar", moved);
		assertTrue(store.prune("s", Set.of("coil_armor#0:bar")));
		assertEquals(Set.of("coil_armor#0:bar", HudLayoutStore.ABILITY_BAR), store.placements("s").keySet());
		assertNotNull(store.get("other", "magnet#0:bar"), "other servers keep theirs");
		assertFalse(store.prune("s", Set.of("coil_armor#0:bar")));
	}

	@Test
	void malformedJsonIsSkipped() {
		HudLayoutStore store = HudLayoutStore.fromJson("""
				{"version":1,"servers":{"s":{"a#0:bar":{"x":"nope"},"b#0:bar":{"x":3,"y":4,"h":"right","v":"bottom","scale":2},
				"c#0:bar":7,"d#0:bar":{"hidden":true}}}}""");
		assertNull(store.get("s", "a#0:bar"));
		assertEquals(new HudPlacement(true, 1, 1, 3, 4, 2.0F, false), store.get("s", "b#0:bar"));
		assertNull(store.get("s", "c#0:bar"));
		assertEquals(HudPlacement.HIDDEN, store.get("s", "d#0:bar"));
	}

	// ---- the painter with an arrangement ----

	private static final class Recorder implements HudPainter.Canvas {
		final List<String> texts = new ArrayList<>();
		final List<int[]> textAt = new ArrayList<>();
		int pushes;
		int pops;
		int[] transform = {0, 0};
		float scale = 1;

		@Override
		public void fill(int x0, int y0, int x1, int y1, int argb) {
		}

		@Override
		public void text(String text, int x, int y, int argb) {
			texts.add(text);
			textAt.add(new int[] {Math.round(transform[0] + x * scale), Math.round(transform[1] + y * scale)});
		}

		@Override
		public int textWidth(String text) {
			return text.length() * 6;
		}

		@Override
		public void texture(DynamicTextureSpec texture, int x, int y, int width, int height, float u0, float v0, float u1,
				float v1) {
		}

		@Override
		public void contentIcon(String owner, int x, int y) {
		}

		@Override
		public void pushTransform(int x, int y, float s) {
			pushes++;
			transform = new int[] {x, y};
			scale = s;
		}

		@Override
		public void popTransform() {
			pops++;
			transform = new int[] {0, 0};
			scale = 1;
		}

		int[] at(String text) {
			return textAt.get(texts.indexOf(text));
		}
	}

	private static final HudPainter.Source SOURCE = new HudPainter.Source() {
		@Override
		public double number(HudBinding binding, String owner) {
			return 0;
		}

		@Override
		public double fraction(HudBinding binding, String owner, DynamicHudElement element) {
			return 0;
		}

		@Override
		public boolean atRest(HudBinding binding, String owner) {
			return false;
		}

		@Override
		public String text(String key) {
			return "";
		}

		@Override
		public double bearing(String target, String owner, double range) {
			return Double.NaN;
		}

		@Override
		public double heading() {
			return 0;
		}

		@Override
		public List<double[]> radar(List<String> filters, double range) {
			return List.of();
		}

		@Override
		public int topRightInset() {
			return 0;
		}
	};

	private record Arrangement(Map<String, HudPlacement> placements, boolean editing, List<String> drawn)
			implements HudPainter.Arranger {
		static String key(HudPainter.Piece piece) {
			return piece == null ? HudLayoutStore.ABILITY_BAR : piece.element().label();
		}

		@Override
		public HudRect placed(HudPainter.Piece piece, int w, int h, int width, int height) {
			HudPlacement placement = placements.get(key(piece));
			return placement == null || !placement.moved() ? null : placement.resolve(w, h, width, height);
		}

		@Override
		public boolean hidden(HudPainter.Piece piece) {
			HudPlacement placement = placements.get(key(piece));
			return placement != null && placement.hidden();
		}

		@Override
		public void drawn(HudPainter.Piece piece, HudRect box, int naturalWidth, int naturalHeight, boolean hidden) {
			drawn.add(key(piece) + (hidden ? " hidden" : ""));
		}
	}

	private static List<HudPainter.Piece> fourCentreLines() {
		List<HudPainter.Piece> pieces = new ArrayList<>();
		for (String label : List.of("Coils 1154", "Coils 978", "Magnet charge 2000", "Coil charge 992")) {
			pieces.add(new HudPainter.Piece("armor", DynamicHudElement.text(label).at(DynamicHudAnchor.CROSSHAIR, 0, 0)));
		}
		return pieces;
	}

	@Test
	void noArrangementDrawsExactlyTheDefaultLayout() {
		Recorder plain = new Recorder();
		HudPainter.paint(plain, SOURCE, 480, 270, fourCentreLines(), List.of());
		Recorder empty = new Recorder();
		HudPainter.paint(empty, SOURCE, 480, 270, fourCentreLines(), List.of(),
				new Arrangement(Map.of(), false, new ArrayList<>()));
		for (String text : plain.texts) assertArrayEquals(plain.at(text), empty.at(text), text);
		assertEquals(0, empty.pushes);
		// The default stack: CROSSHAIR grows downward from height/2 + 12 with 9 px lines and 2 px gaps.
		assertEquals(135 + 12, plain.at("Coils 1154")[1]);
		assertEquals(135 + 12 + 11, plain.at("Coils 978")[1]);
	}

	@Test
	void movedPieceLeavesItsStackAndOthersCloseTheGap() {
		Map<String, HudPlacement> placements = new HashMap<>();
		placements.put("Coils 1154", new HudPlacement(true, -1, -1, 4, 4, 2.0F, false));
		Recorder canvas = new Recorder();
		HudPainter.paint(canvas, SOURCE, 480, 270, fourCentreLines(), List.of(),
				new Arrangement(placements, false, new ArrayList<>()));
		assertArrayEquals(new int[] {4, 4}, canvas.at("Coils 1154"));
		assertEquals(1, canvas.pushes);
		assertEquals(1, canvas.pops);
		assertEquals(135 + 12, canvas.at("Coils 978")[1], "the next line moves up into the freed spot");
	}

	@Test
	void hiddenPiecesAreSkippedUnlessEditing() {
		Map<String, HudPlacement> placements = new HashMap<>();
		placements.put("Coils 978", HudPlacement.HIDDEN);
		Recorder canvas = new Recorder();
		HudPainter.paint(canvas, SOURCE, 480, 270, fourCentreLines(), List.of(),
				new Arrangement(placements, false, new ArrayList<>()));
		assertFalse(canvas.texts.contains("Coils 978"));
		assertEquals(135 + 12 + 11, canvas.at("Magnet charge 2000")[1]);

		List<String> drawn = new ArrayList<>();
		Recorder editing = new Recorder();
		HudPainter.paint(editing, SOURCE, 480, 270, fourCentreLines(), List.of(),
				new Arrangement(placements, true, drawn));
		assertTrue(editing.texts.contains("Coils 978"));
		// Shown pieces keep their real places; the hidden one goes after them.
		assertEquals(135 + 12 + 11, editing.at("Magnet charge 2000")[1]);
		assertEquals(135 + 12 + 33, editing.at("Coils 978")[1]);
		assertEquals(List.of("Coils 1154", "Magnet charge 2000", "Coil charge 992", "Coils 978 hidden"), drawn);
	}

	@Test
	void stackedPiecesStepPastAPlacedOne() {
		// The player parked a line exactly where the second default line would go.
		Map<String, HudPlacement> placements = new HashMap<>();
		HudRect parked = new HudRect(200, 135 + 12 + 11, 80, 9);
		placements.put("Coil charge 992", HudPlacement.of(parked, 480, 270, 1.0F, false));
		Recorder canvas = new Recorder();
		HudPainter.paint(canvas, SOURCE, 480, 270, fourCentreLines(), List.of(),
				new Arrangement(placements, false, new ArrayList<>()));
		int second = canvas.at("Coils 978")[1];
		assertTrue(second >= parked.bottom() + HudSnap.GAP, "stepped below the parked line: " + second);
		assertTrue(canvas.at("Magnet charge 2000")[1] >= second + 9 + HudSnap.GAP);
	}

	/** Frame cost: the default path vs. one with a layout (printed; asserts only a generous bound). */
	@Test
	void arrangementCostsLittle() {
		List<HudPainter.Piece> pieces = fourCentreLines();
		Map<String, HudPlacement> placements = new HashMap<>();
		placements.put("Coils 1154", new HudPlacement(true, -1, -1, 4, 4, 1.5F, false));
		placements.put("Coils 978", new HudPlacement(true, 1, -1, -4, 4, 1.0F, false));
		Arrangement arrangement = new Arrangement(placements, false, new ArrayList<>());
		Recorder canvas = new Recorder();
		for (int i = 0; i < 20_000; i++) {
			canvas.texts.clear();
			canvas.textAt.clear();
			HudPainter.paint(canvas, SOURCE, 480, 270, pieces, List.of());
			canvas.texts.clear();
			canvas.textAt.clear();
			HudPainter.paint(canvas, SOURCE, 480, 270, pieces, List.of(), arrangement);
		}
		long plain = time(() -> HudPainter.paint(canvas, SOURCE, 480, 270, pieces, List.of()), canvas);
		long arranged = time(() -> HudPainter.paint(canvas, SOURCE, 480, 270, pieces, List.of(), arrangement), canvas);
		System.out.println("HUD paint, 4 pieces: default " + plain + " ns, with layout " + arranged + " ns");
		assertTrue(arranged < 50_000, "layout paint " + arranged + " ns");
	}

	private static long time(Runnable paint, Recorder canvas) {
		int rounds = 50_000;
		long start = System.nanoTime();
		for (int i = 0; i < rounds; i++) {
			canvas.texts.clear();
			canvas.textAt.clear();
			paint.run();
		}
		return (System.nanoTime() - start) / rounds;
	}
}
