package com.yeyito.littlechemistry.screen;

import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.ai.preview.ContentPreview;
import com.yeyito.littlechemistry.ai.preview.ScreenPreview;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemVisuals;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationButton;
import com.yeyito.littlechemistry.content.DynamicWorkstationButtonRole;
import com.yeyito.littlechemistry.content.DynamicWorkstationJson;
import com.yeyito.littlechemistry.content.DynamicWorkstationParticleEffect;
import com.yeyito.littlechemistry.content.DynamicWorkstationParticles;
import com.yeyito.littlechemistry.content.DynamicWorkstationRecipeDataSchema;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlot;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlotRole;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationStateChannel;
import com.yeyito.littlechemistry.content.DynamicWorkstationUi;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DynamicScreenSpecTest {
	private static final String SCREEN_BEHAVIOR = """
			import com.yeyito.littlechemistry.behavior.*;
			public final class GeneratedBehaviorImpl implements ScreenBehavior {
			    public void screenAction(DynamicScreenContext c) {}
			}
			""";

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static DynamicTextureSpec picture(int size, String color) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < size; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < size; x++) row.append((x / 4 + y / 4) % 2 == 0 ? '1' : '0');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("202020FF", color), rows);
	}

	static DynamicScreenSpec terminal() {
		return DynamicScreenSpec.create()
				.texture("logo", picture(16, "40C0FFFF"))
				.screen(DynamicScreen.of("main", "Reactor Terminal", 200, 130).withOpenOnUse().widgets(
						DynamicWidget.tabs("tabs", 8, 18, "core:Core", "log:Log"),
						DynamicWidget.image(8, 38, 32, 32, "logo").withTab("core"),
						DynamicWidget.label(46, 40, "Heat {state:heat}C, power {state:power|1}").withTab("core"),
						DynamicWidget.progress(46, 52, 140, 8, "state:heat").withRange(0, 1000).withTab("core"),
						DynamicWidget.slider("rods", 46, 64, 140, "state:rods", 0, 10).withStep(1).withTab("core"),
						DynamicWidget.toggle("auto", 46, 80, "state:auto", "Auto-scram").withTab("core"),
						DynamicWidget.button("scram", 46, 100, 70, 20, "SCRAM").withTab("core"),
						DynamicWidget.textField("name", 120, 100, 70, "state:name").withTab("core"),
						DynamicWidget.list("log", 8, 38, 184, 80, "state:log").withTab("log")))
				.display(DynamicDisplay.text("Heat {state:heat}C").at(0, 1.1, 0).withGlow(true))
				.display(DynamicDisplay.image("logo").at(0, 0, 0.51).fixed(0, 0).withSize(0.8F, 0.8F));
	}

	@Test
	void bindingsParseAndExpand() {
		assertEquals(ScreenBinding.Source.STATE, ScreenBinding.parse("state:heat").source());
		assertEquals("staff:mana", ScreenBinding.parse("meter:staff:mana").argument());
		assertThrows(IllegalArgumentException.class, () -> ScreenBinding.parse("nonsense:x"));
		assertThrows(IllegalArgumentException.class, () -> ScreenBinding.parse("player:wings"));
		Map<String, String> values = Map.of("state:heat", "412.345", "state:mode", "idle");
		assertEquals("Heat 412.3 / idle / -", ScreenBinding.expand("Heat {state:heat|1} / {state:mode} / {state:none}",
				values::get));
		assertTrue(ScreenBinding.truthy("1"));
		assertFalse(ScreenBinding.truthy("0"));
		assertFalse(ScreenBinding.truthy("false"));
		assertFalse(ScreenBinding.truthy(""));
		assertTrue(ScreenBinding.parse("state:x").writable());
		assertFalse(ScreenBinding.parse("player:health").writable());
	}

	@Test
	void validationReportsLayoutAndReferenceProblems() throws Exception {
		var outcome = ValidationProblems.collect(() -> DynamicScreenSpec.create()
				.screen(DynamicScreen.of("main", "Main", 100, 60).widgets(
						DynamicWidget.button("go", 10, 10, 60, 20, "Go"),
						DynamicWidget.button("go", 10, 34, 60, 20, "Again"),
						DynamicWidget.image(80, 40, 40, 40, "missing")))
				.validate());
		String problems = String.join("\n", outcome.problems()) + (outcome.failure() == null ? ""
				: outcome.failure().getMessage());
		assertTrue(problems.contains("go"), problems);
		assertTrue(problems.contains("missing"), problems);
		assertThrows(IllegalArgumentException.class, () -> DynamicWidget.slider("s", 0, 0, 50, "player:health", 0, 1));
	}

	@Test
	void jsonRoundTripKeepsEverything() {
		DynamicScreenSpec spec = terminal().book(null);
		assertEquals(spec, ScreenJson.decode(JsonParser.parseString(ScreenJson.encode(spec).toString()).getAsJsonObject()));
		DynamicScreenSpec book = DynamicScreenSpec.create().book(DynamicBook.of("Lore", "Sage").page("One").page("Two"));
		assertEquals(book, ScreenJson.decode(ScreenJson.encode(book)));
		assertEquals(List.of("One", "Two"), book.book().pages());
	}

	@Test
	void catalogKeepsScreensAndRulesApply() {
		DynamicContentDefinition definition = item("lore_book",
				DynamicScreenSpec.create().book(DynamicBook.of("Lore", "Sage").page("Once upon a time")));
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(definition));
		assertEquals(definition.screens(), DynamicContentJson.decode(encoded).definitions().getFirst().screens());
		assertNull(item("plain", DynamicScreenSpec.create()).screens());
		assertThrows(IllegalArgumentException.class, () -> ScreenRules.forDefinition(
				DynamicScreenSpec.create().book(DynamicBook.of("Lore", "Sage").page("x")), DynamicContentType.BLOCK));
	}

	@Test
	void generatedDefinitionsCarryScreensIntoTheCommittedDefinition() throws Exception {
		DynamicScreenSpec spec = terminal();
		DynamicContentDefinition definition = com.yeyito.littlechemistry.content.GeneratedDefinitions.check(
				DynamicContentType.BLOCK, null, "Reactor Terminal", block(spec, SCREEN_BEHAVIOR), List.of());
		assertEquals(spec, definition.screens());
	}

	@Test
	void entityDisplayStateDecodes() {
		String encoded = "heat\u0002412\u0001mode\u0002idle";
		assertEquals("412", ScreenServer.decodeState(encoded, "heat"));
		assertEquals("idle", ScreenServer.decodeState(encoded, "mode"));
		assertNull(ScreenServer.decodeState(encoded, "hea"));
		assertNull(ScreenServer.decodeState("", "heat"));
	}

	@Test
	void workstationWidgetsRoundTripAndCheckChannels() {
		DynamicWorkstationSpec spec = workstation(DynamicWidget.slider("speed", 10, 60, 80, "channel:speed", 0, 10),
				DynamicWidget.label(100, 60, "Speed {channel:speed}"));
		DynamicWorkstationSpec decoded = DynamicWorkstationJson.decode(DynamicWorkstationJson.encode(spec));
		assertEquals(spec.ui().widgets(), decoded.ui().widgets());
		assertThrows(IllegalArgumentException.class, () -> workstation(
				DynamicWidget.slider("speed", 10, 60, 80, "channel:missing", 0, 10)));
		assertThrows(IllegalArgumentException.class, () -> workstation(DynamicWidget.slot(10, 10, 0)));
	}

	@Test
	void verifierFlagsButtonsWithoutCallbackAndBadSlots() throws Exception {
		GeneratedContentSpec block = block(DynamicScreenSpec.create().screen(DynamicScreen.of("main", "Main", 180, 100)
				.withOpenOnUse().widgets(DynamicWidget.button("go", 8, 20, 60, 20, "Go"), DynamicWidget.slot(8, 50, 3),
						DynamicWidget.label(8, 80, "{meter:mana}"))), DynamicBehaviorSource.completeLegacySource(null));
		var outcome = ValidationProblems.collect(() -> {
			ScreenVerifier.validate(block, block.behaviorSource(), DynamicContentType.BLOCK, "terminal");
			return null;
		});
		String problems = String.join("\n", outcome.problems());
		assertTrue(problems.contains("ScreenBehavior"), problems);
		assertTrue(problems.contains("slot widgets"), problems);
		assertTrue(problems.contains("meter:mana"), problems);

		GeneratedContentSpec good = block(terminal(), SCREEN_BEHAVIOR);
		var clean = ValidationProblems.collect(() -> {
			ScreenVerifier.validate(good, SCREEN_BEHAVIOR, DynamicContentType.BLOCK, "terminal");
			return null;
		});
		assertEquals(List.of(), clean.problems());
	}

	@Test
	void previewRendersScreensDisplaysAndBook() throws Exception {
		Path out = Path.of("build/test-previews/screens");
		Files.createDirectories(out);
		GeneratedContentSpec content = block(terminal(), SCREEN_BEHAVIOR);
		List<ContentPreview.Sheet> sheets = ScreenPreview.write(content, out);
		assertEquals(List.of("screens.png", "displays.png"), sheets.stream().map(ContentPreview.Sheet::file).toList());
		assertTrue(Files.size(out.resolve("screens.png")) > 1000);
		List<String> pages = List.of("The first age began when the stars fell into the sea and the sea boiled for a "
				+ "thousand years.", "Second page.");
		DynamicBook book = DynamicBook.of("Lore", "Sage");
		for (String page : pages) book = book.page(page);
		Path bookOut = Path.of("build/test-previews/book");
		Files.createDirectories(bookOut);
		ScreenPreview.write(GeneratedContentBuilder.create().texture(picture(16, "C08040FF"))
				.item(DynamicItemProperties.ordinary(1, Rarity.COMMON, false, 0, 0))
				.rarity(DynamicRarity.COMMON).description("A book.").screens(DynamicScreenSpec.create().book(book))
				.build(DynamicBehaviorSource.completeLegacySource(null)), bookOut);
		assertTrue(Files.exists(bookOut.resolve("book.png")));
	}

	private static GeneratedContentSpec block(DynamicScreenSpec screens, String behavior) {
		return GeneratedContentBuilder.create().texture(picture(16, "808080FF")).block(DynamicBlockProperties.DEFAULT)
				.blockModel(cube()).rarity(DynamicRarity.COMMON).description("A terminal.").screens(screens).build(behavior);
	}

	private static com.yeyito.littlechemistry.content.DynamicBlockModel cube() {
		DynamicTextureSpec texture = picture(16, "808080FF");
		var textures = List.of(new com.yeyito.littlechemistry.content.DynamicBlockTexture("side",
				com.yeyito.littlechemistry.content.DynamicTextureAsset.sha256(renderPng(texture)), texture));
		var faces = new java.util.EnumMap<net.minecraft.core.Direction, com.yeyito.littlechemistry.content.DynamicBlockModelFace>(
				net.minecraft.core.Direction.class);
		for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
			faces.put(direction, new com.yeyito.littlechemistry.content.DynamicBlockModelFace("side", null));
		}
		return new com.yeyito.littlechemistry.content.DynamicBlockModel(textures, "side", faces, List.of());
	}

	private static byte[] renderPng(DynamicTextureSpec texture) {
		try {
			return texture.renderPng();
		} catch (java.io.IOException failure) {
			throw new java.io.UncheckedIOException(failure);
		}
	}

	private static DynamicContentDefinition item(String name, DynamicScreenSpec screens) {
		return new DynamicContentDefinition(DynamicContentType.ITEM, name, "Book", "A book.",
				DynamicRarity.COMMON, 0L, "0".repeat(64), picture(16, "C08040FF"), null, null,
				null, DynamicItemProperties.ordinary(1, Rarity.COMMON, false, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, null,
				com.yeyito.littlechemistry.content.DynamicItemComponents.NONE, null, List.of(), null, null, null, null,
				null, null, null, null, null, screens);
	}

	private static DynamicWorkstationSpec workstation(DynamicWidget... widgets) {
		var schema = JsonParser.parseString(
				"{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}").getAsJsonObject();
		return new DynamicWorkstationSpec(
				List.of(new DynamicWorkstationSlot("input", DynamicWorkstationSlotRole.INPUT, 20, 20, 64, true, true, null, null),
						new DynamicWorkstationSlot("result", DynamicWorkstationSlotRole.OUTPUT, 138, 20, 64, false, true, null,
								null)),
				new DynamicWorkstationUi(176, 166, 7, 84, "202020FF", List.of(), List.of(),
						List.of(new DynamicWorkstationButton("make", DynamicWorkstationButtonRole.MAKE_RECIPE, "Make", 70, 30, 76,
								20, null)), List.of(new DynamicWorkstationStateChannel("speed", 0, 10, 3))).withWidgets(widgets),
				"Takes 20 ticks.", "It makes things.", new DynamicWorkstationRecipeDataSchema(schema),
				new DynamicWorkstationParticles(
						new DynamicWorkstationParticleEffect("electric_spark", 2, 0.32, 0.08, 0.04),
						new DynamicWorkstationParticleEffect("happy_villager", 2, 0.32, 0.08, 0.04)));
	}

	@Test
	void defaultTextLightensOnDarkBackdrops() {
		WidgetPainter.State light = backdropState(WidgetPainter.LIGHT_BACKDROP);
		WidgetPainter.State dark = backdropState(0xFF101820);
		List<DynamicWidget> widgets = List.of(
				DynamicWidget.panel(0, 0, 100, 40).withBackground(0xFF202040),
				DynamicWidget.label(4, 4, "On the panel"),
				DynamicWidget.label(4, 60, "Below the panel"));
		assertEquals(0xFF202040, WidgetPainter.backdropAt(widgets, 1, light));
		assertEquals(WidgetPainter.LIGHT_BACKDROP, WidgetPainter.backdropAt(widgets, 2, light));
		assertEquals(0xFF101820, WidgetPainter.backdropAt(widgets, 2, dark));
		assertTrue(WidgetPainter.dark(0xFF202040));
		assertFalse(WidgetPainter.dark(WidgetPainter.LIGHT_BACKDROP));
		assertFalse(WidgetPainter.dark(0x00000000), "a see-through backdrop keeps the default text");
	}

	private static WidgetPainter.State backdropState(int backdrop) {
		return new WidgetPainter.State() {
			@Override public String value(String binding) { return ""; }
			@Override public boolean tabActive(String tab) { return true; }
			@Override public int hovered() { return -1; }
			@Override public int focused() { return -1; }
			@Override public String editing(int index) { return null; }
			@Override public int scroll(int index) { return 0; }
			@Override public int selected(int index) { return -1; }
			@Override public double dragging(int index) { return Double.NaN; }
			@Override public long ticks() { return 0; }
			@Override public int backdrop() { return backdrop; }
		};
	}
}
