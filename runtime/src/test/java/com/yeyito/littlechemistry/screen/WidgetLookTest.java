package com.yeyito.littlechemistry.screen;

import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.ai.preview.ScreenPreview;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Themes, nine-slice textures, gauges, held buttons and animation for generated screens. */
class WidgetLookTest {
	private static final ScreenTheme DARK = new ScreenTheme(true, 0xFF101216, 0xFF2A333D, 0xFFE6E8EC, 0xFFE6E8EC,
			0xFF8A939E, 0xFF4FE0C8, 0xFF15181E, 0xFF0A0B0E, 0xFF262C34, 0xFF236A60, 0xFF2E8F80, 0xFFE6E8EC, 0xFF1E232A,
			0xFF0A0B0E, 0xFF2A333D);

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@AfterEach
	void resetTheme() {
		ScreenTheme.useForHost(null);
	}

	/** A 12x12 frame texture: 3-pixel border colour 1, middle colour 2. */
	static DynamicTextureSpec frameTexture() {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 12; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 12; x++) row.append(x < 3 || y < 3 || x > 8 || y > 8 ? '1' : '2');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("00000000", "4FE0C8FF", "15181EFF"), rows);
	}

	static DynamicScreenSpec boiler() {
		return DynamicScreenSpec.create().withTheme("host")
				.texture("frame", frameTexture())
				.texture("belt", DynamicScreenSpecTest.picture(16, "806040FF"))
				.screen(DynamicScreen.of("boiler", "Boiler", 220, 150).withOpenOnUse().widgets(
						DynamicWidget.panel(6, 18, 100, 60).withTexture("frame").withNineSlice(3),
						DynamicWidget.progress(14, 26, 40, 40, "state:pressure").withGauge(DynamicWidget.Gauge.RING)
								.withText("{state:pressure}"),
						DynamicWidget.progress(60, 26, 40, 40, "state:heat").withGauge(DynamicWidget.Gauge.DIAL)
								.withText("Heat"),
						DynamicWidget.progress(112, 26, 100, 8, "state:fuel").withGauge(DynamicWidget.Gauge.SEGMENTS)
								.withSegments(8),
						DynamicWidget.progress(112, 40, 40, 30, "state:speed").withGauge(DynamicWidget.Gauge.ARC),
						DynamicWidget.image(6, 84, 100, 8, "belt").withAnimation(DynamicWidget.Animation.SCROLL_X),
						DynamicWidget.button("pump", 112, 80, 60, 20, "Pump").withHold().withBinding("state:pumping"),
						DynamicWidget.label(112, 106, "Overheat").withColor(0xFFFF5A4A).withWhen("state:hot")
								.withAnimation(DynamicWidget.Animation.PULSE),
						DynamicWidget.toggle("auto", 6, 100, "state:auto", "Auto"),
						DynamicWidget.textField("name", 6, 120, 100, "state:name"),
						DynamicWidget.slot(160, 120, 0)));
	}

	@Test
	void newFieldsRoundTripAndOldJsonStillReads() {
		DynamicScreenSpec spec = boiler();
		DynamicScreenSpec decoded = ScreenJson.decode(JsonParser.parseString(ScreenJson.encode(spec).toString())
				.getAsJsonObject());
		assertEquals(spec, decoded);
		assertEquals("host", decoded.theme());
		DynamicWidget plain = DynamicWidget.progress(0, 0, 10, 4, "state:x");
		var json = ScreenJson.encodeWidget(plain);
		assertFalse(json.has("gauge") || json.has("slice") || json.has("hold") || json.has("animation"),
				"defaults stay out of the catalog so older readers see the same JSON");
		assertEquals(plain, ScreenJson.decodeWidget(json));
		assertNull(DynamicScreenSpec.create().theme(), "no theme chosen stays out of the catalog");
	}

	@Test
	void validationExplainsMisuse() {
		assertThrows(IllegalArgumentException.class, () -> DynamicWidget.label(0, 0, "x").withGauge(DynamicWidget.Gauge.RING));
		assertThrows(IllegalArgumentException.class, () -> DynamicWidget.label(0, 0, "x").withHold());
		assertThrows(IllegalArgumentException.class,
				() -> DynamicWidget.button("b", 0, 0, 20, 20, "B").withBinding("player:health").withHold());
		assertThrows(IllegalArgumentException.class,
				() -> DynamicWidget.label(0, 0, "x").withAnimation(DynamicWidget.Animation.SCROLL_X));
		assertThrows(IllegalArgumentException.class,
				() -> DynamicWidget.panel(0, 0, 10, 10).withNineSlice(DynamicWidget.MAX_SLICE + 1));
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenSpec.create().withTheme("neon"));
		assertEquals(DynamicWidget.Animation.PULSE, DynamicWidget.Animation.parse("pulse"));
		assertEquals(DynamicWidget.Gauge.SEGMENTS, DynamicWidget.Gauge.parse("Segments"));
	}

	@Test
	void themeReplacesOnlyDefaultColours() {
		DynamicWidget bar = DynamicWidget.progress(0, 0, 10, 4, "state:x");
		DynamicWidget themed = WidgetPainter.themed(bar, DARK);
		assertEquals(DARK.accent(), themed.color());
		assertEquals(DARK.track(), themed.background());
		DynamicWidget red = bar.withColor(0xFFFF0000);
		assertEquals(0xFFFF0000, WidgetPainter.themed(red, DARK).color(), "a colour the model chose stays");
		assertEquals(DARK.text(), WidgetPainter.themed(DynamicWidget.label(0, 0, "x"), DARK).color());
		ScreenTheme.useForHost(DARK);
		assertSame(DARK, ScreenTheme.named("host"));
		assertSame(ScreenTheme.VANILLA, ScreenTheme.named(null));
		assertSame(DARK, DynamicScreenSpec.create().withTheme("host").look());
	}

	@Test
	void nineSliceKeepsCornersAndStretchesTheMiddle() {
		Recorder canvas = new Recorder();
		WidgetPainter.nineSlice(canvas, frameTexture(), 10, 20, 60, 30, 3);
		assertEquals(9, canvas.textures.size());
		float[] topLeft = canvas.textures.getFirst();
		assertArrayEquals(new float[] {10, 20, 3, 3, 0, 0, 0.25f, 0.25f}, topLeft, 1e-6f, "corner keeps its pixel size");
		float[] middle = canvas.textures.get(4);
		assertArrayEquals(new float[] {13, 23, 54, 24, 0.25f, 0.25f, 0.75f, 0.75f}, middle, 1e-6f);
		float[] bottomRight = canvas.textures.get(8);
		assertEquals(67, bottomRight[0]);
		assertEquals(47, bottomRight[1]);
	}

	@Test
	void ringFillsItsShareOfTheAnnulus() {
		Recorder full = new Recorder();
		WidgetPainter.arc(full, 20, 20, 10, 6, 0, 360, 0xFFFFFFFF);
		Recorder half = new Recorder();
		WidgetPainter.arc(half, 20, 20, 10, 6, 0, 180, 0xFFFFFFFF);
		double annulus = Math.PI * (100 - 36);
		assertEquals(annulus, full.pixels.size(), annulus * 0.08);
		assertEquals(full.pixels.size() / 2.0, half.pixels.size(), full.pixels.size() * 0.06);
		for (long pixel : half.pixels) assertTrue((int) (pixel >> 32) >= 20, "clockwise from 12 o'clock: right half first");
		for (long pixel : full.pixels) {
			int x = (int) (pixel >> 32);
			int y = (int) pixel;
			assertTrue(x >= 10 && x < 30 && y >= 10 && y < 30);
		}
		assertTrue(full.fills < 60, "one fill per run, not per pixel: " + full.fills);
	}

	@Test
	void segmentsLightOneByOne() {
		Recorder canvas = new Recorder();
		DynamicWidget fuel = DynamicWidget.progress(0, 0, 79, 6, "state:fuel").withRange(0, 1)
				.withGauge(DynamicWidget.Gauge.SEGMENTS).withSegments(8);
		WidgetPainter.paint(canvas, List.of(fuel), java.util.Map.of(), state("state:fuel", "0.5"));
		assertEquals(8, canvas.fills);
		assertEquals(4, canvas.fillColors.stream().filter(color -> color == 0xFF3AC23A).count());
	}

	@Test
	void previewDrawsTheRichScreenInTheHostLook() throws Exception {
		ScreenTheme.useForHost(DARK);
		Path out = Path.of("build/test-previews/rich");
		Files.createDirectories(out);
		GeneratedContentSpec content = DynamicScreenSpecTest.block(boiler(), """
				import com.yeyito.littlechemistry.behavior.*;
				public final class GeneratedBehaviorImpl implements ScreenBehavior {
				    public void screenAction(DynamicScreenContext c) {}
				}
				""");
		ScreenPreview.write(content, out);
		assertTrue(Files.size(out.resolve("screens.png")) > 1000);
	}

	private static final String BEHAVIOR = """
			public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
			}
			""";

	@Test
	void hostMayMakeItsLookTheDefaultForNewScreens() {
		DynamicScreenSpec unset = DynamicScreenSpec.create().screen(DynamicScreen.of("s", "S", 100, 60));
		assertSame(ScreenTheme.VANILLA, unset.withDefaultTheme().look());
		ScreenTheme.useForHost(DARK, true);
		assertEquals("host", unset.withDefaultTheme().theme());
		assertSame(DARK, unset.withDefaultTheme().look());
		// Saved content without a theme keeps the vanilla look; choosing vanilla survives the default and JSON.
		assertSame(ScreenTheme.VANILLA, unset.look());
		DynamicScreenSpec vanilla = unset.withTheme("vanilla");
		assertEquals("vanilla", vanilla.withDefaultTheme().theme());
		assertEquals("vanilla", ScreenJson.decode(ScreenJson.encode(vanilla)).theme());
		assertSame(ScreenTheme.VANILLA, vanilla.look());
		ScreenTheme.useForHost(DARK);
		assertEquals(null, unset.withDefaultTheme().theme());
	}

	@Test
	void ellipsisKeepsOneLineWithinTheWidth() {
		java.util.function.ToIntFunction<String> width = text -> text.length() * 6;
		assertEquals("Short", WidgetPainter.ellipsize("Short", 60, width));
		String cut = WidgetPainter.ellipsize("Banked fire, three cells left", 60, width);
		assertTrue(cut.endsWith("...") && cut.length() * 6 <= 60, cut);
		DynamicWidget label = DynamicWidget.label(0, 0, "{state:fire}").withWidth(60).withEllipsis();
		assertEquals(1, WidgetPainter.labelLines(label, "one two three four five six", width,
				(text, w) -> List.of(text, text)).size());
		assertThrows(IllegalArgumentException.class, () -> DynamicWidget.label(0, 0, "x").withEllipsis());
		DynamicWidget round = ScreenJson.decodeWidget(JsonParser.parseString(
				ScreenJson.encodeWidget(label.withSample("Banked fire")).toString()).getAsJsonObject());
		assertTrue(round.ellipsis());
		assertEquals("Banked fire", round.sample());
	}

	@Test
	void verifyFindsDynamicTextRunningIntoItsNeighbour() {
		GeneratedContentSpec clash = DynamicScreenSpecTest.block(DynamicScreenSpec.create()
				.screen(DynamicScreen.of("s", "S", 200, 60).widgets(
						DynamicWidget.label(8, 20, "{state:fire_text}"),
						DynamicWidget.label(92, 20, "Drum {state:drum}").withAlign(DynamicWidget.Align.CENTER))), BEHAVIOR);
		List<String> problems = ScreenPreview.textCollisions(clash);
		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("{state:fire_text}"), problems.get(0));
		GeneratedContentSpec bounded = DynamicScreenSpecTest.block(DynamicScreenSpec.create()
				.screen(DynamicScreen.of("s", "S", 200, 60).widgets(
						DynamicWidget.label(8, 20, "{state:fire_text}").withWidth(50).withEllipsis()
								.withSample("Cold grate"),
						DynamicWidget.label(110, 20, "Drum {state:drum}").withAlign(DynamicWidget.Align.CENTER)
								.withSample("Drum 1000/1000"))), BEHAVIOR);
		assertEquals(List.of(), ScreenPreview.textCollisions(bounded));
		// Alternatives (different when) never show together.
		GeneratedContentSpec alternatives = DynamicScreenSpecTest.block(DynamicScreenSpec.create()
				.screen(DynamicScreen.of("s", "S", 200, 60).widgets(
						DynamicWidget.label(8, 20, "Burning").withWhen("state:lit"),
						DynamicWidget.label(8, 20, "Cold").withWhen("state:cold"))), BEHAVIOR);
		assertEquals(List.of(), ScreenPreview.textCollisions(alternatives));
	}

	private static WidgetPainter.State state(String binding, String value) {
		return new WidgetPainter.State() {
			@Override public String value(String b) { return b.equals(binding) ? value : ""; }
			@Override public boolean tabActive(String tab) { return true; }
			@Override public int hovered() { return -1; }
			@Override public int focused() { return -1; }
			@Override public String editing(int index) { return null; }
			@Override public int scroll(int index) { return 0; }
			@Override public int selected(int index) { return -1; }
			@Override public double dragging(int index) { return Double.NaN; }
			@Override public long ticks() { return 0; }
		};
	}

	/** Records what the painter draws. */
	static final class Recorder implements WidgetPainter.Canvas {
		final List<float[]> textures = new ArrayList<>();
		final Set<Long> pixels = new HashSet<>();
		final List<Integer> fillColors = new ArrayList<>();
		int fills;

		@Override
		public void fill(int x0, int y0, int x1, int y1, int argb) {
			fills++;
			fillColors.add(argb);
			for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) pixels.add((long) x << 32 | (y & 0xFFFFFFFFL));
		}

		@Override public void text(String text, int x, int y, int argb, boolean shadow, int scale) {}
		@Override public int textWidth(String text) { return text.length() * 6; }

		@Override
		public void texture(DynamicTextureSpec texture, int x, int y, int width, int height, float u0, float v0, float u1,
				float v1) {
			textures.add(new float[] {x, y, width, height, u0, v0, u1, v1});
		}

		@Override public void item(String itemId, int x, int y, int scale) {}
		@Override public void slot(int x, int y) {}
		@Override public void button(int x, int y, int width, int height, boolean hovered, boolean active) {}
		@Override public List<String> wrap(String text, int width) { return List.of(text); }
	}
}
